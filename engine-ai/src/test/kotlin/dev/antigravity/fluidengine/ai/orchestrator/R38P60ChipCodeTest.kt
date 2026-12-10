package dev.antigravity.fluidengine.ai.orchestrator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · P-60 (PampAI). I marcatori `[[tipo:valore]]` dei chip si cercano e si tolgono **solo fuori dal codice**: dai recinti
 * (```` ``` ```` e `~~~`, anche non chiusi) e dagli spezzoni `in linea`. Prima `ChipParser.extract` girava su tutto il testo e
 * `np.array([[1, 2]])` veniva salvato come `np.array()`: il codice si rovinava per sempre, perche' il testo si pulisce prima
 * di finire in `Exchange.answer`.
 *
 * I marcatori di prova sono quelli veri (`[[apri:…]]`): da R38 un `[[…]]` e' un chip solo se comincia con un tipo conosciuto
 * (vedi `R38ChipTypesTest`), e `[[1, 2]]` e' testo comunque.
 */
class R38P60ChipCodeTest {
  private val fence = "```"
  private val inside = "[[apri:Dentro]]"

  private fun extract(text: String, known: Set<String>? = null) =
    ChipParser.extract(text, accept = { known == null || it.id in known })

  // --- Il codice di numpy e di Python resta intero (sono `[[…]]` che non sono mai stati chip) --------------------------

  @Test
  fun `il codice con le doppie parentesi quadre resta intero, nel recinto e in linea`() {
    val text = "Ecco:\n\n$fence python\nimport numpy as np\na = np.array([[1, 2]])\nm = [[0] * 3 for _ in range(3)]\n$fence\n\n" +
      "In linea: `np.array([[1, 2]])` e ``[[0] * 3 for _ in range(3)]``.\n\nFatto."
    val (clean, chips) = extract(text)
    assertEquals(text, clean)
    assertTrue(chips.isEmpty())
  }

  // --- Un marcatore vero dentro il codice resta, fuori diventa un chip ----------------------------------------------------

  @Test
  fun `un marcatore vero dentro un recinto resta, uno in fondo diventa un chip`() {
    val text = "Ecco:\n\n$fence python\nx = '$inside'\n$fence\n\nOra la previsione.\n\n[[apri:Meteo]] [[conversazione:Radar]]"
    val (clean, chips) = extract(text)
    assertEquals(listOf(AnswerChip("apri", "Meteo"), AnswerChip("conversazione", "Radar")), chips)
    assertEquals("Ecco:\n\n$fence python\nx = '$inside'\n$fence\n\nOra la previsione.", clean)
  }

  @Test
  fun `un marcatore vero dentro uno spezzone in linea resta`() {
    val (clean, chips) = extract("Scrivi `$inside` oppure ``a`$inside``, poi [[apri:Meteo]]")
    assertEquals(listOf(AnswerChip("apri", "Meteo")), chips)
    assertEquals("Scrivi `$inside` oppure ``a`$inside``, poi", clean)
  }

  @Test
  fun `il recinto con la tilde vale come quello con gli apici`() {
    val text = "Prima.\n\n~~~\n$inside\n~~~\n\nDopo."
    val (clean, chips) = extract(text)
    assertEquals(text, clean)
    assertTrue(chips.isEmpty())
  }

  @Test
  fun `un recinto di tilde dentro uno di apici resta codice, e il contrario`() {
    val a = "$fence\n~~~\n$inside\n~~~\n$fence\n[[apri:Fuori]]"
    val (cleanA, chipsA) = extract(a)
    assertEquals(listOf(AnswerChip("apri", "Fuori")), chipsA)
    assertEquals("$fence\n~~~\n$inside\n~~~\n$fence", cleanA)
    val b = "~~~\n$fence\n$inside\n$fence\n~~~\n[[apri:Fuori]]"
    val (cleanB, chipsB) = extract(b)
    assertEquals(listOf(AnswerChip("apri", "Fuori")), chipsB)
    assertEquals("~~~\n$fence\n$inside\n$fence\n~~~", cleanB)
  }

  @Test
  fun `un recinto da quattro apici si chiude solo con almeno quattro, e dentro ce ne sono tre`() {
    val text = "````\n$fence\n$inside\n$fence\n````\n[[apri:Fuori]]"
    val (clean, chips) = extract(text)
    assertEquals(listOf(AnswerChip("apri", "Fuori")), chips)
    assertEquals("````\n$fence\n$inside\n$fence\n````", clean)
  }

  @Test
  fun `la chiusura vale solo con almeno gli stessi segni`() {
    val text = "````\n$fence\n$inside\n$fence\n"
    val (clean, chips) = extract(text)
    assertTrue(chips.isEmpty())
    assertEquals(text, clean)
  }

  // --- Un recinto non chiuso: niente si toglie dopo la sua apertura -----------------------------------------------------

  @Test
  fun `dopo un recinto non chiuso non si toglie niente`() {
    val text = "Prima [[apri:Meteo]]\n\n$fence python\nx = a[[1, 2]]\n[[apri:Altro]]\nnon chiudo mai"
    val (clean, chips) = extract(text)
    assertEquals(listOf(AnswerChip("apri", "Meteo")), chips)
    assertEquals("Prima\n\n$fence python\nx = a[[1, 2]]\n[[apri:Altro]]\nnon chiudo mai", clean)
  }

  @Test
  fun `una tilde non chiusa come un recinto di apici non chiuso`() {
    val text = "~~~\n$inside\nancora codice"
    val (clean, chips) = extract(text)
    assertTrue(chips.isEmpty())
    assertEquals(text, clean)
  }

  // --- Gli apici soli e le barre rovesciate -----------------------------------------------------------------------------

  @Test
  fun `un apice solo nel paragrafo non apre un codice`() {
    val (clean, chips) = extract("Un apice ` solo. [[apri:Meteo]]")
    assertEquals(listOf(AnswerChip("apri", "Meteo")), chips)
    assertEquals("Un apice ` solo.", clean)
  }

  @Test
  fun `un apice senza chiusura non copre il paragrafo dopo`() {
    val (clean, chips) = extract("Un apice ` solo.\n\nAltro paragrafo con ` un altro.\n\n[[apri:Meteo]]")
    assertEquals(listOf(AnswerChip("apri", "Meteo")), chips)
    assertEquals("Un apice ` solo.\n\nAltro paragrafo con ` un altro.", clean)
  }

  @Test
  fun `l'apice con la barra rovescia non apre un codice`() {
    val (clean, chips) = extract("Scrivi \\`prima [[apri:Meteo]] e dopo\\` fine")
    assertEquals(listOf(AnswerChip("apri", "Meteo")), chips)
    assertEquals("Scrivi \\`prima  e dopo\\` fine", clean)
  }

  @Test
  fun `un marcatore che contiene un codice in linea non e un marcatore`() {
    val (clean, chips) = extract("Guarda [[apri:a `b` c]] e [[apri:Meteo]]")
    assertEquals(listOf(AnswerChip("apri", "Meteo")), chips)
    assertEquals("Guarda [[apri:a `b` c]] e", clean)
  }

  // --- Il codice resta com'era, byte per byte ------------------------------------------------------------------------------

  @Test
  fun `il codice del recinto non si ritocca nemmeno negli spazi e nelle righe vuote`() {
    val code = "def f():  \n    return 1\n\n\n\nprint(f())   "
    val text = "Ecco.\n\n$fence python\n$code\n$fence\n\n[[apri:Radar]]"
    val (clean, chips) = extract(text)
    assertEquals(listOf(AnswerChip("apri", "Radar")), chips)
    assertEquals("Ecco.\n\n$fence python\n$code\n$fence", clean)
  }

  @Test
  fun `un recinto non chiuso in fondo tiene anche i suoi spazi e i suoi a capo finali`() {
    val text = "Testo\n\n$fence py\nx = 1  \n\n"
    assertEquals(text, extract(text).first)
    // Un testo che finisce fuori dal codice si pulisce in fondo come prima.
    assertEquals("Testo", extract("Testo  \n\n\n").first)
    assertEquals("Testo", extract("  \n\nTesto").first)
  }

  @Test
  fun `i marcatori fuori dal codice si puliscono come prima, negli spazi in fondo alla riga e nelle righe vuote di troppo`() {
    val (clean, chips) = extract("Uno.   \n\n\n\nDue [[apri:Radar]]  \n\n\n[[conversazione:Bologna]]")
    assertEquals(listOf(AnswerChip("apri", "Radar"), AnswerChip("conversazione", "Bologna")), chips)
    assertEquals("Uno.\n\nDue", clean)
  }

  @Test
  fun `il testo senza codice si comporta come oggi`() {
    val known = setOf("apri", "conversazione", "impostazioni")
    val (text, chips) = extract(
      "Pioverà alle 18, dice il radar.\n\n[[apri:Radar]] [[conversazione:Bologna]] [[segue:Altro]] [[impostazioni:Aspetto]] [[apri:Orario]]",
      known,
    )
    assertEquals("Pioverà alle 18, dice il radar.", text)
    assertEquals(
      listOf(AnswerChip("apri", "Radar"), AnswerChip("conversazione", "Bologna"), AnswerChip("impostazioni", "Aspetto")),
      chips,
    )
  }
}

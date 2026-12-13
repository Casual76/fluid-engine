package dev.antigravity.fluidengine.ai.orchestrator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · Decisione di Alessio. Un `[[…]]` e' un chip **solo se comincia con un tipo conosciuto seguito da `:`**. I tipi di serie sono
 * un elenco di `ChipParser` ([ChipParser.KnownTypes]): quelli che il prompt di PampAI chiede al modello (`apri`, `url`,
 * `conversazione`, `luogo`, `impostazioni`, `promemoria`) piu' `segue` (i suggerimenti di seguito, P-46). Un tipo senza valore
 * (`promemoria`, [ChipParser.ValuelessTypes]) vale anche **senza i due punti**; gli altri restano `tipo:valore`. Tutto il resto
 * (`[[1, 2]]`, `[[x]]`, `[[nota]]`, `[[radar]]`) resta **testo normale**: non e' un chip e non si toglie, ne' dal testo salvato
 * ne' da quello mostrato (la stessa regola in `FluidMarkdownParser` con `hideChipMarkers`; la parita' la prova
 * `R38ChipParityTest` in `engine-ai-ui`). L'app allarga l'elenco con `AskInput.chipTypes` (`R38ChipTypesAppTest`).
 */
class R38ChipTypesTest {

  private fun parse(text: String, followUps: Int = 0, max: Int = 3) = ChipParser.parse(text, max = max, followUps = followUps)

  @Test
  fun `i tipi di serie sono quelli del prompt di PampAI piu' segue`() {
    assertEquals(setOf("apri", "url", "conversazione", "luogo", "impostazioni", "promemoria", "segue"), ChipParser.KnownTypes)
  }

  @Test
  fun `tutti i chip che il prompt di PampAI chiede al modello sono riconosciuti, promemoria senza i due punti compreso`() {
    val parsed = parse(
      "Ecco.\n\n[[apri:app]] [[url:https://example.com/x?a=1&b=2]] [[conversazione:id]] [[luogo:nome]] [[impostazioni:sezione]] [[promemoria]]",
      max = 10,
    )
    assertEquals("Ecco.", parsed.text)
    assertEquals(
      listOf(
        AnswerChip("apri", "app"), AnswerChip("url", "https://example.com/x?a=1&b=2"), AnswerChip("conversazione", "id"),
        AnswerChip("luogo", "nome"), AnswerChip("impostazioni", "sezione"), AnswerChip("promemoria", null),
      ),
      parsed.chips,
    )
  }

  @Test
  fun `ogni tipo conosciuto con i due punti e un chip`() {
    for (type in ChipParser.KnownTypes) {
      val parsed = parse("Ecco.\n\n[[$type:Valore]]")
      assertEquals("Ecco.", parsed.text)
      // C-6b3: coi seguiti spenti `segue` si toglie ma non e' un chip d'azione.
      assertEquals(if (type == "segue") emptyList() else listOf(AnswerChip(type, "Valore")), parsed.chips)
    }
  }

  @Test
  fun `un tipo senza valore vale anche senza i due punti, gli altri no`() {
    val bare = parse("Ricordami [[promemoria]] e anche [[promemoria:domani alle 9]] e [[Promemoria]].")
    assertEquals("Ricordami  e anche  e .", bare.text)
    assertEquals(listOf(AnswerChip("promemoria", null), AnswerChip("promemoria", "domani alle 9")), bare.chips)
    // Gli altri tipi senza i due punti restano testo.
    val text = "Prova [[apri]] e [[url]] e [[luogo]] e [[conversazione]] e [[impostazioni]] e [[segue]] e [[apri Meteo]]."
    val plain = parse(text)
    assertEquals(text, plain.text)
    assertTrue(plain.chips.isEmpty())
  }

  @Test
  fun `quello che non comincia con un tipo conosciuto resta testo, e non e un chip`() {
    val text = "Una matrice [[1, 2]] e [[x]] e [[nota]] e [[radar]] e [[page:voti]] e [[Idee]] e [[nowcast]] e [[orario:9]]."
    val parsed = parse(text)
    assertEquals(text, parsed.text)
    assertTrue(parsed.chips.isEmpty())
    assertTrue(parsed.followUps.isEmpty())
  }

  @Test
  fun `il tipo comincia subito dopo le parentesi e si legge senza badare alle maiuscole`() {
    val parsed = parse("Ecco [[ apri:Spazio]] e [[Apri:Meteo]] e [[CONVERSAZIONE:Radar]] e [[ promemoria]]")
    assertEquals("Ecco [[ apri:Spazio]] e  e  e [[ promemoria]]", parsed.text)
    assertEquals(listOf(AnswerChip("apri", "Meteo"), AnswerChip("conversazione", "Radar")), parsed.chips)
  }

  @Test
  fun `un valore vuoto non e un marcatore per i tipi che vogliono un valore`() {
    val text = "Ecco [[apri:]] e [[apri:   ]] e [[url:]] e [[segue:]] e [[luogo: ]] fine"
    val parsed = parse(text, followUps = 3)
    assertEquals(text, parsed.text)
    assertTrue(parsed.chips.isEmpty())
    assertTrue(parsed.followUps.isEmpty())
    // Un tipo senza valore, invece, anche con i due punti vuoti.
    val bare = parse("Ecco [[promemoria:]] e [[promemoria: ]] fine")
    assertEquals("Ecco  e  fine", bare.text)
    assertEquals(listOf(AnswerChip("promemoria", null)), bare.chips)
  }

  @Test
  fun `il filtro dell'app decide fra i tipi conosciuti, e gli altri tipi conosciuti spariscono`() {
    val parsed = ChipParser.parse("Ecco.\n\n[[apri:Meteo]] [[impostazioni:Aspetto]] [[promemoria]]", accept = { it.id == "apri" })
    assertEquals("Ecco.", parsed.text)
    assertEquals(listOf(AnswerChip("apri", "Meteo")), parsed.chips)
  }

  @Test
  fun `un marcatore troppo lungo o su piu righe resta testo`() {
    val long = "[[apri:" + "a".repeat(201) + "]]"
    assertEquals(long, parse(long).text)
    val twoLines = "Ecco [[apri:Me\nteo]] fine"
    assertEquals(twoLines, parse(twoLines).text)
    assertTrue(parse(twoLines).chips.isEmpty())
    // Al limite entra.
    assertEquals(listOf(AnswerChip("apri", "a".repeat(200))), parse("[[apri:" + "a".repeat(200) + "]]").chips)
  }

  @Test
  fun `un marcatore dentro un altro non lascia avanzi`() {
    val parsed = parse("Testo\n\n[[segue:[[apri:X]]]]", followUps = 3)
    assertEquals("Testo", parsed.text)
    assertEquals(listOf(AnswerChip("apri", "X")), parsed.chips)
    assertTrue(parsed.followUps.isEmpty())
    assertEquals("Testo", parse("Testo\n\n[[apri:[[apri:X]]]]").text)
    // Anche a piu' livelli, e col guscio vuoto che resta dopo averli tolti: via tutto, ma un `[[apri:]]` scritto da solo resta.
    assertEquals("Testo", parse("Testo\n\n[[apri:[[segue:[[url:x]]]]]]").text)
    assertEquals("Testo [[apri:]]", parse("Testo [[apri:]] [[apri:[[url:x]]]]").text)
  }

  @Test
  fun `un marcatore sconosciuto in fondo e testo, e non e un marcatore fra gli altri`() {
    // `[[nota]]` e' testo: dopo `segue` c'e' contenuto, quindi il seguito non e' in fondo alla risposta.
    val parsed = parse("Testo\n\n[[segue:Fammi un esempio]] [[nota]]", followUps = 3)
    assertTrue(parsed.followUps.isEmpty())
    assertEquals("Testo\n\n [[nota]]", parsed.text)
    // Un marcatore conosciuto dopo, invece, non e' contenuto.
    assertEquals(listOf(AnswerChip("segue", "Fammi un esempio")), parse("Testo\n\n[[segue:Fammi un esempio]] [[apri:Meteo]]", followUps = 3).followUps)
    // Nemmeno uno senza valore.
    assertEquals(listOf(AnswerChip("segue", "Fammi un esempio")), parse("Testo\n\n[[segue:Fammi un esempio]] [[promemoria]]", followUps = 3).followUps)
  }

  @Test
  fun `extract e parse restano d'accordo sui tipi`() {
    val text = "Ecco [[apri:Meteo]] e [[1, 2]] e [[segue:Uno]] e [[promemoria]]"
    val (clean, chips) = ChipParser.extract(text)
    assertEquals(parse(text).text, clean)
    assertEquals(parse(text).chips, chips)
    assertEquals("Ecco  e [[1, 2]] e  e", clean)
  }
}

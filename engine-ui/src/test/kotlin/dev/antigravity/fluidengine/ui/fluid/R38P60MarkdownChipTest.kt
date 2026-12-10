package dev.antigravity.fluidengine.ui.fluid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · P-60 (PampAI), il lato del Markdown. Con `hideChipMarkers` i marcatori dei chip (`[[apri:…]]`, `[[segue:…]]`,
 * `[[conversazione:…]]`, `[[impostazioni:…]]`) si tolgono dal testo **solo fuori dal codice**: i recinti (anche non chiusi) e,
 * da R38, anche gli spezzoni `in linea`. Prima la pulizia girava su tutto il paragrafo prima della lettura in linea, e
 * `` `[[apri:Meteo]]` `` perdeva il marcatore. E da R38 un `[[…]]` che non comincia con un tipo conosciuto e `:` (`[[1, 2]]`,
 * `[[Idee]]`, `[[radar]]`) e' testo e resta.
 *
 * Accanto a `FluidMarkdownParserTest` («i marcatori dei chip spariscono quando l'assistente lo chiede»).
 */
class R38P60MarkdownChipTest {
  private val chips = FluidMarkdownOptions(hideChipMarkers = true)
  private val fence = "```"
  private val inside = "[[apri:Dentro]]"

  private fun inlines(text: String, options: FluidMarkdownOptions = chips) = FluidMarkdownParser.inlines(text, options)

  private fun t(text: String) = FluidMdInline.Text(text)

  private fun code(text: String) = FluidMdInline.Code(text)

  // --- Il codice in linea resta intero ------------------------------------------------------------------------------------

  @Test
  fun `un marcatore vero in linea nel codice resta`() {
    assertEquals(
      listOf(t("Usa "), code(inside), t(" ora")),
      inlines("Usa `$inside` ora"),
    )
  }

  @Test
  fun `il codice con due apici e con un apice dentro resta intero`() {
    assertEquals(
      listOf(t("Scrivi "), code("a$inside e `b` e [[apri:Altro]]"), t(" qui")),
      inlines("Scrivi ``a$inside e `b` e [[apri:Altro]]`` qui"),
    )
  }

  @Test
  fun `il codice di numpy e di Python in linea resta intero, e non e mai stato un marcatore`() {
    assertEquals(listOf(t("Usa "), code("np.array([[1, 2]])"), t(" ora")), inlines("Usa `np.array([[1, 2]])` ora"))
    assertEquals(
      listOf(t("Una griglia: "), code("[[0] * 3 for _ in range(3)]"), t(".")),
      inlines("Una griglia: `[[0] * 3 for _ in range(3)]`."),
    )
  }

  // --- Un marcatore vero fuori dal codice sparisce ancora -----------------------------------------------------------------

  @Test
  fun `un marcatore vero vicino al codice sparisce, il codice no`() {
    assertEquals(
      listOf(t("Usa "), code(inside), t(" ora ")),
      inlines("Usa `$inside` ora [[apri:Meteo]]"),
    )
    assertEquals(listOf(t("Apri la pagina  ora")), inlines("Apri la pagina [[apri:voti]] ora"))
  }

  @Test
  fun `i seguiti spariscono dal testo con la stessa regola, fuori dal codice`() {
    assertEquals(listOf(t("Ecco. ")), inlines("Ecco. [[segue:Fammi un esempio]]"))
    assertEquals(listOf(t("Ecco "), code("[[segue:Fammi un esempio]]")), inlines("Ecco `[[segue:Fammi un esempio]]`"))
  }

  @Test
  fun `l'apice solo non apre un codice e il marcatore dopo sparisce`() {
    assertEquals(listOf(t("Un apice ` solo  fine")), inlines("Un apice ` solo [[apri:Meteo]] fine"))
  }

  @Test
  fun `l'apice con la barra rovescia non apre un codice`() {
    assertEquals(listOf(t("Scrivi `prima  e dopo` fine")), inlines("Scrivi \\`prima [[apri:Meteo]] e dopo\\` fine"))
  }

  @Test
  fun `un marcatore che contiene un codice in linea non e un marcatore`() {
    assertEquals(listOf(t("Guarda [[apri:a "), code("b"), t(" c]] ora")), inlines("Guarda [[apri:a `b` c]] ora"))
  }

  @Test
  fun `il codice in linea in un paragrafo di piu righe resta intero`() {
    val blocks = FluidMarkdownParser.parse("Usa `$inside\n[[apri:Altro]]` ora [[apri:Meteo]]\ne basta.", chips)
    val paragraph = blocks.single() as FluidMdBlock.Paragraph
    assertEquals(listOf(t("Usa "), code("$inside [[apri:Altro]]"), t(" ora  e basta.")), paragraph.inlines)
  }

  // --- La decisione di Alessio: solo un tipo conosciuto e i due punti ----------------------------------------------------------

  @Test
  fun `quello che non comincia con un tipo conosciuto resta testo`() {
    val text = "Una matrice [[1, 2]] e [[x]] e [[nota]] e [[radar]] e [[page:voti]] e [[Idee]] e [[apri]] e [[ apri:x]] e [[ promemoria]] e [[nowcast]]."
    assertEquals(listOf(t(text)), inlines(text))
  }

  @Test
  fun `i tipi conosciuti spariscono, anche con le maiuscole, e promemoria anche senza i due punti`() {
    assertEquals(
      listOf(t("a  b  c  d  e  f  g  h  i")),
      inlines("a [[apri:x]] b [[segue:y]] c [[conversazione:z]] d [[IMPOSTAZIONI:w]] e [[url:https://example.com/a?b=1]] f [[luogo:Bologna]] g [[promemoria]] h [[promemoria:domani]] i"),
    )
    // Gli altri senza i due punti restano testo.
    assertEquals(listOf(t("[[apri]] [[url]] [[luogo]] [[segue]]")), inlines("[[apri]] [[url]] [[luogo]] [[segue]]"))
  }

  @Test
  fun `un marcatore dentro un altro non lascia avanzi, e uno troppo lungo resta testo`() {
    assertEquals(listOf(t("a ")), inlines("a [[segue:[[apri:X]]]]"))
    val long = "[[apri:" + "a".repeat(201) + "]]"
    assertEquals(listOf(t(long)), inlines(long))
  }

  // --- I recinti, anche non chiusi ------------------------------------------------------------------------------------------

  @Test
  fun `il recinto resta intero e il testo dopo perde il marcatore`() {
    val blocks = FluidMarkdownParser.parse("Prima [[apri:Meteo]]\n\n$fence python\nx = $inside\n$fence\n\nDopo [[segue:Altro]]", chips)
    assertEquals(
      listOf(
        FluidMdBlock.Paragraph(listOf(t("Prima "))),
        FluidMdBlock.CodeBlock("python", "x = $inside", closed = true),
        FluidMdBlock.Paragraph(listOf(t("Dopo "))),
      ),
      blocks,
    )
  }

  @Test
  fun `dopo un recinto non chiuso non si toglie niente`() {
    val blocks = FluidMarkdownParser.parse("Prima [[apri:Meteo]]\n\n$fence python\nx = $inside\n[[apri:Altro]]", chips)
    assertEquals(
      listOf(
        FluidMdBlock.Paragraph(listOf(t("Prima "))),
        FluidMdBlock.CodeBlock("python", "x = $inside\n[[apri:Altro]]", closed = false),
      ),
      blocks,
    )
  }

  @Test
  fun `il recinto con la tilde resta intero`() {
    val block = FluidMarkdownParser.parse("~~~\nb = $inside\n~~~", chips).single()
    assertEquals(FluidMdBlock.CodeBlock(null, "b = $inside", closed = true), block)
  }

  // --- Dentro elenchi, citazioni e tabelle ---------------------------------------------------------------------------------

  @Test
  fun `il codice in linea resta intero in un elenco, in una citazione, in un titolo e in una tabella`() {
    val list = FluidMarkdownParser.parse("- usa `$inside` [[apri:Meteo]]", chips).single() as FluidMdBlock.ListBlock
    assertEquals(listOf(t("usa "), code(inside), t(" ")), list.items.single().inlines)
    val quote = FluidMarkdownParser.parse("> usa `$inside`", chips).single() as FluidMdBlock.Quote
    assertEquals(listOf(t("usa "), code(inside)), (quote.blocks.single() as FluidMdBlock.Paragraph).inlines)
    val heading = FluidMarkdownParser.parse("## Il `$inside`", chips).single() as FluidMdBlock.Heading
    assertEquals(listOf(t("Il "), code(inside)), heading.inlines)
    val table = FluidMarkdownParser.parse("| a | b |\n|---|---|\n| `$inside` | y [[apri:Meteo]] |", chips).single() as FluidMdBlock.Table
    assertEquals(listOf(code(inside)), table.rows.single()[0])
    assertEquals(listOf(t("y ")), table.rows.single()[1])
  }

  // --- Di serie le parentesi doppie restano testo ----------------------------------------------------------------------------

  @Test
  fun `di serie le parentesi doppie restano testo, anche accanto al codice`() {
    assertEquals(
      listOf(t("vedi [[Idee]] e [[apri:Meteo]] e "), code(inside)),
      inlines("vedi [[Idee]] e [[apri:Meteo]] e `$inside`", FluidMarkdownOptions()),
    )
  }

  // --- plainText e la condivisione tengono il codice com'era -------------------------------------------------------------

  @Test
  fun `il testo senza segni tiene il codice com'era`() {
    val md = "Usa `$inside`.\n\n$fence python\nm = '[[segue:Dentro]]'\n$fence\n\n[[apri:Radar]]"
    assertEquals(
      "Usa $inside.\nm = '[[segue:Dentro]]'",
      FluidMarkdownParser.plainText(md, includeCode = true, options = chips),
    )
    // Per la voce di sistema il recinto si salta, ma lo spezzone in linea e' parte della frase e resta com'e'.
    assertEquals("Usa $inside.", FluidMarkdownParser.plainText(md, options = chips))
    assertTrue(FluidMarkdownParser.plainText("[[apri:Radar]]", options = chips).isEmpty())
  }
}

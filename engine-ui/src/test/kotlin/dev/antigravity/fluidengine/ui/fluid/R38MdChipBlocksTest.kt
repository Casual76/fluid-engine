package dev.antigravity.fluidengine.ui.fluid

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * R38 · P-60, il lato del Markdown nei blocchi. Il lettore di blocchi riconosce un recinto come lo riconosce `ChipParser`
 * (la parita' la prova `R38ChipParityTest` in `engine-ai-ui`):
 * - un recinto di apici non ha altri apici nella riga di apertura: `` ```print(1)``` stampa `` e' uno spezzone in linea, non un
 *   recinto non chiuso che si mangia il resto (con la tilde invece la riga puo' avere gli apici);
 * - un recinto sulla riga di una voce d'elenco (`1. ` + tre apici) e' della voce, col suo codice rientrato, e si chiude con la
 *   sua riga di chiusura anche se rientrata.
 */
class R38MdChipBlocksTest {
  private val chips = FluidMarkdownOptions(hideChipMarkers = true)
  private val fence = "```"
  private val inside = "[[apri:Dentro]]"
  private val outside = "[[apri:Fuori]]"

  private fun parse(text: String) = FluidMarkdownParser.parse(text, chips)

  private fun t(text: String) = FluidMdInline.Text(text)

  private fun code(text: String, closed: Boolean = true, language: String? = null) = FluidMdBlock.CodeBlock(language, text, closed)

  private fun survivors(text: String): List<String> =
    Regex("\\[\\[[a-z]+:[^\\]]*]]").findAll(FluidMarkdownParser.plainText(text, includeCode = true, options = chips)).map { it.value }.toList()

  // --- La riga di apertura ---------------------------------------------------------------------------------------------------

  @Test
  fun `tre apici e altri apici sulla stessa riga sono uno spezzone in linea, non un recinto`() {
    val blocks = parse("${fence}print(1)$fence stampa\nx = $inside\n\n$outside")
    assertEquals(
      listOf(
        FluidMdBlock.Paragraph(listOf(FluidMdInline.Code("print(1)"), t(" stampa x = "))),
        FluidMdBlock.Paragraph(emptyList()),
      ),
      blocks,
    )
  }

  @Test
  fun `una riga di apertura con un solo gruppo di apici e un recinto, con il linguaggio`() {
    assertEquals(listOf(code("x = $inside", language = "py")), parse("${fence}py\nx = $inside\n$fence"))
    assertEquals(listOf(code("x = $inside", closed = false, language = "py")), parse("${fence}py\nx = $inside"))
  }

  @Test
  fun `una tilde puo avere gli apici nella riga di apertura, ed e un recinto`() {
    assertEquals(listOf("[[apri:Dentro]]"), survivors("~~~ `x`\ny = $inside\n~~~\n$outside"))
  }

  // --- Una voce d'elenco con il recinto sulla sua riga ---------------------------------------------------------------------

  @Test
  fun `un recinto sulla riga del numero e della voce, chiuso`() {
    val blocks = parse("1. ${fence}py\n   x = $inside\n   $fence\n\nDopo $outside")
    assertEquals(
      listOf(
        FluidMdBlock.ListBlock(true, 1, listOf(FluidMdListItem(emptyList(), listOf(code("x = $inside", language = "py"))))),
        FluidMdBlock.Paragraph(listOf(t("Dopo "))),
      ),
      blocks,
    )
    val bullets = parse("- $fence\n  x = $inside\n  $fence\n$outside")
    assertEquals(
      listOf(
        FluidMdBlock.ListBlock(false, 1, listOf(FluidMdListItem(emptyList(), listOf(code("x = $inside"))))),
        FluidMdBlock.Paragraph(emptyList()),
      ),
      bullets,
    )
  }

  @Test
  fun `un recinto sulla riga della voce, non chiuso, finisce alla prima riga non rientrata`() {
    assertEquals(
      listOf(FluidMdBlock.ListBlock(true, 1, listOf(FluidMdListItem(emptyList(), listOf(code("x = $inside", closed = false, language = "py")))))),
      parse("1. ${fence}py\n   x = $inside"),
    )
    assertEquals(
      listOf(
        FluidMdBlock.ListBlock(true, 1, listOf(FluidMdListItem(emptyList(), listOf(code("x = $inside", closed = false, language = "py"))))),
        FluidMdBlock.Paragraph(listOf(t("Dopo "))),
      ),
      parse("1. ${fence}py\n   x = $inside\nDopo $outside"),
    )
  }

  @Test
  fun `un recinto rientrato sotto una voce o in una voce figlia resta intero`() {
    assertEquals(listOf("[[apri:Dentro]]"), survivors("- a\n  ${fence}py\n  x = $inside\n  $fence\n$outside"))
    assertEquals(listOf("[[apri:Dentro]]"), survivors("- a\n  - ${fence}py\n    x = $inside\n    $fence\n$outside"))
  }

  // --- Le citazioni ---------------------------------------------------------------------------------------------------------

  @Test
  fun `un recinto in una citazione, chiuso e non chiuso`() {
    assertEquals(
      listOf(FluidMdBlock.Quote(listOf(code("x = $inside"))), FluidMdBlock.Paragraph(emptyList())),
      parse("> $fence\n> x = $inside\n> $fence\n\n$outside"),
    )
    assertEquals(
      listOf(FluidMdBlock.Quote(listOf(code("x = $inside", closed = false, language = "py"))), FluidMdBlock.Paragraph(listOf(t("Dopo ")))),
      parse("> ${fence}py\n> x = $inside\n\nDopo $outside"),
    )
  }

  // --- Gli spezzoni voce per voce --------------------------------------------------------------------------------------------

  @Test
  fun `un apice per voce non si chiude fra le voci, e in un paragrafo si`() {
    val list = parse("- usa ` qui\n- poi $outside e ` la").single() as FluidMdBlock.ListBlock
    assertEquals(listOf(listOf(t("usa ` qui")), listOf(t("poi  e ` la"))), list.items.map { it.inlines })
    // Un numero che non e uno non interrompe il paragrafo: lo spezzone si chiude e il marcatore dentro resta.
    assertEquals(listOf("[[apri:Dentro]]"), survivors("testo ` qui\n3. poi $inside e ` la"))
  }
}

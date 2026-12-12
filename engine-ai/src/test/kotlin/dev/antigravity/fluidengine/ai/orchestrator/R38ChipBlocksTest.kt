package dev.antigravity.fluidengine.ai.orchestrator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · P-60, la lettura del codice dentro citazioni, elenchi, tabelle e titoli, con gli a capo di Windows. `ChipParser` legge
 * il testo come lo legge `FluidMarkdownParser` (la parita' la prova `R38ChipParityTest` in `engine-ai-ui`):
 * - un recinto si riconosce anche dopo i `>` di una citazione e dopo il segno di una voce d'elenco (`1. ` o `- `), e finisce
 *   dove finisce la sua citazione o la sua voce;
 * - gli spezzoni in linea si cercano **voce per voce**, citazione per citazione e cella per cella, non per paragrafo;
 * - un marcatore tolto non lascia un `>` o un `-` da soli.
 *
 * `Dentro` e' un marcatore vero in un posto di codice (resta), `Fuori` uno in un posto di testo (diventa un chip).
 */
class R38ChipBlocksTest {
  private val fence = "```"
  private val inside = "[[apri:Dentro]]"
  private val outside = "[[apri:Fuori]]"
  private val chipOut = AnswerChip("apri", "Fuori")

  private fun parse(text: String) = ChipParser.parse(text, followUps = 3)

  /** Il testo salvato e' [text] senza il marcatore `Fuori`, e il chip e' uno solo. */
  private fun assertOnlyOutsideGoes(expected: String, text: String) {
    val parsed = parse(text)
    assertEquals(expected, parsed.text)
    assertEquals(listOf(chipOut), parsed.chips)
  }

  private fun assertAllKept(text: String) {
    val parsed = parse(text)
    assertEquals(text, parsed.text)
    assertTrue(parsed.chips.isEmpty())
  }

  // --- Le citazioni ---------------------------------------------------------------------------------------------------------

  @Test
  fun `un recinto chiuso dentro una citazione resta, il testo dopo perde il marcatore`() {
    assertOnlyOutsideGoes("> $fence\n> x = $inside\n> $fence", "> $fence\n> x = $inside\n> $fence\n\n$outside")
  }

  @Test
  fun `un recinto non chiuso in una citazione finisce con la citazione`() {
    assertOnlyOutsideGoes(
      "> ${fence}py\n> x = $inside\n\nDopo",
      "> ${fence}py\n> x = $inside\n\nDopo $outside",
    )
  }

  @Test
  fun `un recinto in una citazione dentro una citazione`() {
    assertOnlyOutsideGoes(
      "> > $fence\n> > $inside\n> > $fence\n> testo",
      "> > $fence\n> > $inside\n> > $fence\n> testo $outside",
    )
  }

  @Test
  fun `gli spezzoni di una citazione si cercano dentro la citazione`() {
    // Le due righe sono una citazione sola: l'apice della prima si chiude su quello della seconda.
    assertAllKept("> usa ` qui\n> poi $inside e ` la")
    // Un apice in una citazione non copre il testo fuori dalla citazione.
    assertOnlyOutsideGoes("> usa ` qui\n\npoi  e ` la", "> usa ` qui\n\npoi $outside e ` la")
  }

  @Test
  fun `un marcatore tolto da solo in una citazione non lascia il segno`() {
    assertOnlyOutsideGoes("Testo\n> altro", "Testo\n> $outside\n> altro")
    assertOnlyOutsideGoes("Testo", "Testo\n> > $outside")
  }

  // --- Gli elenchi -------------------------------------------------------------------------------------------------------------

  @Test
  fun `un recinto sulla riga del numero resta intero, chiuso e non chiuso`() {
    assertOnlyOutsideGoes("1. ${fence}py\n   x = $inside\n   $fence", "1. ${fence}py\n   x = $inside\n   $fence\n\n$outside")
    assertOnlyOutsideGoes("- $fence\n  x = $inside\n  $fence", "- $fence\n  x = $inside\n  $fence\n$outside")
    // Non chiuso: finisce alla prima riga non rientrata.
    assertOnlyOutsideGoes("1. ${fence}py\n   x = $inside\nDopo", "1. ${fence}py\n   x = $inside\nDopo $outside")
    // Non chiuso e senza altro: tutto il resto e' codice.
    assertAllKept("1. ${fence}py\n   x = $inside\n   y = 2")
  }

  @Test
  fun `un recinto rientrato sotto una voce resta intero`() {
    assertOnlyOutsideGoes("- a\n  ${fence}py\n  x = $inside\n  $fence", "- a\n  ${fence}py\n  x = $inside\n  $fence\n$outside")
  }

  @Test
  fun `gli spezzoni di un elenco si cercano voce per voce`() {
    // Un apice per voce non si chiude fra le voci: il marcatore della seconda e' testo.
    assertOnlyOutsideGoes("- usa ` qui\n- poi  e ` la", "- usa ` qui\n- poi $outside e ` la")
    assertOnlyOutsideGoes("1. usa ` qui\n2. poi  e ` la", "1. usa ` qui\n2. poi $outside e ` la")
    // Dentro la stessa voce, anche su piu' righe rientrate, lo spezzone si chiude.
    assertAllKept("- usa ` qui\n  poi $inside e ` la")
  }

  @Test
  fun `un numero che non e uno non interrompe un paragrafo, uno si`() {
    assertAllKept("testo ` qui\n3. poi $inside e ` la")
    assertOnlyOutsideGoes("testo ` qui\n1. poi  e ` la", "testo ` qui\n1. poi $outside e ` la")
  }

  @Test
  fun `un marcatore tolto da solo in una voce non lascia il segno della voce`() {
    assertOnlyOutsideGoes("Testo\n- altro", "Testo\n- $outside\n- altro")
    assertOnlyOutsideGoes("Testo\n2. altro", "Testo\n1. $outside\n2. altro")
  }

  // --- I titoli e le tabelle ----------------------------------------------------------------------------------------------------

  @Test
  fun `un titolo e' una riga sola`() {
    assertOnlyOutsideGoes("# Titolo `a\nb`", "# Titolo `a\nb` $outside")
    assertAllKept("# Titolo `$inside`\nb")
  }

  @Test
  fun `gli spezzoni di una tabella si cercano cella per cella`() {
    val head = "| a | b |\n|---|---|\n"
    assertOnlyOutsideGoes("$head| `x | ` |", "$head| `x | $outside` |")
    assertOnlyOutsideGoes("$head| `a$inside` |  |", "$head| `a$inside` | $outside |")
    // Senza la riga dei trattini non e' una tabella: e' un paragrafo, e lo spezzone si chiude.
    assertAllKept("a | `x | $inside` |")
  }

  // --- Gli a capo di Windows e Unicode ---------------------------------------------------------------------------------------

  @Test
  fun `con gli a capo di Windows il codice e il resto restano come sono`() {
    val parsed = parse("Testo\r\n$fence\r\nx = $inside\r\n$fence\r\n$outside\r\n[[segue:Altro]]")
    assertEquals("Testo\r\n$fence\r\nx = $inside\r\n$fence", parsed.text)
    assertEquals(listOf(chipOut), parsed.chips)
    assertEquals(listOf(AnswerChip("segue", "Altro")), parsed.followUps)
    // Un recinto non chiuso con gli a capo di Windows.
    assertAllKept("Testo\r\n${fence}py\r\nx = $inside\r\n")
  }

  @Test
  fun `con le emoji e le lettere accentate`() {
    val parsed = parse("Ciao 👋 `[[apri:😀]]` [[apri:Città]]\n\n[[segue:Ancora 👋]]")
    assertEquals("Ciao 👋 `[[apri:😀]]`", parsed.text)
    assertEquals(listOf(AnswerChip("apri", "Città")), parsed.chips)
    assertEquals(listOf(AnswerChip("segue", "Ancora 👋")), parsed.followUps)
  }

  // --- La riga di apertura ----------------------------------------------------------------------------------------------------

  @Test
  fun `tre apici e altri apici sulla stessa riga sono uno spezzone in linea, non un recinto`() {
    assertOnlyOutsideGoes(
      "${fence}print(1)$fence stampa\nx =",
      "${fence}print(1)$fence stampa\nx = $outside\n\n",
    )
    // Il marcatore dopo, sulla riga di sotto, e' testo: non c'e' nessun recinto non chiuso a coprirlo.
    val parsed = parse("${fence}print(1)$fence stampa\n\n$outside")
    assertEquals(listOf(chipOut), parsed.chips)
    assertEquals("${fence}print(1)$fence stampa", parsed.text)
  }

  @Test
  fun `una tilde puo avere apici nella riga di apertura, ed e un recinto`() {
    assertOnlyOutsideGoes("~~~ `x`\ny = $inside\n~~~", "~~~ `x`\ny = $inside\n~~~\n$outside")
  }

  @Test
  fun `un recinto rientrato di quattro spazi vale lo stesso`() {
    assertOnlyOutsideGoes("Testo:\n\n    $fence\n    x = $inside\n    $fence", "Testo:\n\n    $fence\n    x = $inside\n    $fence\n\n$outside")
  }

  @Test
  fun `senza marcatori il testo resta come prima, e il codice anche`() {
    val text = "Uno.  \n\n\n\n$fence\na  \n\n\n\nb\n$fence\n\nDue"
    // Fuori dal codice la pulizia e' quella di prima; dentro, niente si tocca.
    assertEquals("Uno.\n\n$fence\na  \n\n\n\nb\n$fence\n\nDue", parse(text).text)
  }

  // --- Il segno di una voce o di una citazione se ne va solo se la riga e' tutta del marcatore ------------------------------

  @Test
  fun `una voce o una citazione che ha ancora del codice sulla riga tiene il suo segno`() {
    assertOnlyOutsideGoes("-  `ls`", "- $outside `ls`")
    assertOnlyOutsideGoes("1.  `ls -la`\n2. altro", "1. $outside `ls -la`\n2. altro")
    assertOnlyOutsideGoes(">  `x`", "> $outside `x`")
    assertOnlyOutsideGoes("`a` -", "`a` - $outside")
    assertOnlyOutsideGoes("Usa `ls` -", "Usa `ls` - $outside")
    // Se il marcatore e' tutta la riga, il segno se ne va, anche con del codice sulla riga dopo e anche dopo del codice.
    assertOnlyOutsideGoes("`ls`", "- $outside\n`ls`")
    assertOnlyOutsideGoes("`ls`\n- altro", "`ls`\n- $outside\n- altro")
  }

  // --- Le citazioni profonde non fanno traboccare la pila ---------------------------------------------------------------------

  @Test
  fun `una citazione profondissima non fa traboccare niente`() {
    for (n in listOf(3_000, 20_000)) {
      val quote = parse(">".repeat(n) + " $outside")
      assertEquals("", quote.text)
      assertEquals(listOf(chipOut), quote.chips)
      val tail = parse("Testo\n" + "> ".repeat(n) + "[[segue:a]]")
      assertEquals("Testo", tail.text)
      assertEquals(listOf(AnswerChip("segue", "a")), tail.followUps)
      val plain = ">".repeat(n) + " testo"
      assertEquals(plain, parse(plain).text)
    }
  }

  // --- Una voce numerata che non apre un elenco non apre un recinto; la tabulazione come la legge il lettore Markdown ----------

  @Test
  fun `una voce numerata dopo un paragrafo non e una voce, quindi nemmeno un recinto`() {
    // Solo `1` interrompe un paragrafo: «2)» ne e' la continuazione, e gli apici senza chiusura non coprono niente.
    assertOnlyOutsideGoes("testo\n2) ```", "testo\n2) ```\n$outside")
    assertOnlyOutsideGoes("testo ` qui\n3. ```", "testo ` qui\n3. ```\n$outside")
    // Con `1` si' (apre l'elenco), e il recinto e' della voce.
    assertAllKept("testo\n1. ```\n   $inside")
  }

  @Test
  fun `una voce rientrata con la tabulazione si legge come la legge il lettore Markdown`() {
    // La tabulazione vale quattro colonne. Come con gli spazi l'apice del paragrafo non entra nella voce.
    assertOnlyOutsideGoes("`\n\t- `", "`\n\t- $outside`")
    assertOnlyOutsideGoes("a\n\t- ```\n```", "a\n\t- ```\n$outside```")
    assertOnlyOutsideGoes("`\n\t1. `", "`\n\t1. $outside`")
    assertAllKept("\t- ```\n\t\t$inside\n\t\t```")
    assertOnlyOutsideGoes("`\n  - `", "`\n  - $outside`")
  }
}

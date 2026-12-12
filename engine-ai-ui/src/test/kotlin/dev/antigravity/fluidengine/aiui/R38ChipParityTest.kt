package dev.antigravity.fluidengine.aiui

import dev.antigravity.fluidengine.ai.orchestrator.ChipParser
import dev.antigravity.fluidengine.aiui.markdown.FluidAssistantMarkdownOptions
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdownParser
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · P-60. La parita' fra il testo **salvato** (`ChipParser`, in `engine-ai`) e il testo **mostrato** (`FluidMarkdownParser`
 * con `FluidAssistantMarkdownOptions`, in `engine-ui`): i due moduli non si conoscono, quindi leggono il codice con due
 * lettori scritti a parte. Questa prova passa gli **stessi testi** ai due e controlla che i marcatori che restano siano gli
 * stessi: quelli dentro il codice. Se i due lettori si scostano (un recinto che uno vede e l'altro no, un apice che si chiude
 * in uno e non nell'altro) il testo salvato e quello mostrato dicono cose diverse, e un chip sparisce o resta a meta'.
 *
 * `Dentro` e' un marcatore vero in un posto di codice, `Fuori` uno in un posto di testo.
 */
class R38ChipParityTest {
  private val f = "```"
  private val inside = "[[apri:Dentro]]"
  private val outside = "[[apri:Fuori]]"
  /** I tipi dell'app della seconda prova: due di piu' di quelli di serie. */
  private val appTypes = ChipParser.KnownTypes + setOf("radar", "page")

  /** Un marcatore di quelli di [types] (con i due punti, o senza: `promemoria` e i tipi dell'app). */
  private fun markerOf(types: Set<String>): Regex {
    val names = types.joinToString("|")
    val bare = types.filter { it in ChipParser.ValuelessTypes || it !in ChipParser.KnownTypes }.joinToString("|")
    return Regex("\\[\\[(?:(?:$names):[^\\[\\]\\n]{0,200}|(?:$bare))]]", RegexOption.IGNORE_CASE)
  }

  /** I marcatori che il testo salvato si porta ancora dietro (senza gli apici: il testo mostrato non li ha). */
  private fun savedSurvivors(text: String, types: Set<String> = ChipParser.KnownTypes): List<String> =
    markerOf(types).findAll(ChipParser.parse(text, types = types).text).map { it.value.replace("`", "") }.toList()

  /** I marcatori che il testo mostrato (senza segni, col codice) si porta ancora dietro. */
  private fun shownSurvivors(text: String, types: Set<String> = ChipParser.KnownTypes): List<String> {
    val options = FluidAssistantMarkdownOptions.copy(chipTypes = types)
    return markerOf(types).findAll(FluidMarkdownParser.plainText(text, includeCode = true, options = options)).map { it.value.replace("`", "") }.toList()
  }

  @Test fun profonditaEParentesiIncomplete() {
    val quote = ">".repeat(5000)
    val source = "$quote $f\n$quote $inside\n$quote $f\n$outside"
    org.junit.Assert.assertEquals(listOf(inside), savedSurvivors(source))
    org.junit.Assert.assertEquals(listOf(inside), shownSurvivors(source))
    val raw = "[[apri:abc ".repeat(200_000) + "fine"
    val elapsed = kotlin.system.measureTimeMillis {
      assertTrue(ChipParser.parse(raw).text == raw)
      assertTrue(FluidMarkdownParser.plainText(raw, options = FluidAssistantMarkdownOptions) == raw)
    }
    assertTrue("Parità su ${raw.length} caratteri in $elapsed ms", elapsed < 5000)
  }

  @Test fun tabERecintoSuVoce() {
    for (marker in listOf("-", "1.", "1)")) {
      val source = "> \t$marker ${f}kt\n> \t\t$inside\n> \t\t$f\n> $outside"
      org.junit.Assert.assertEquals(listOf(inside), savedSurvivors(source))
      org.junit.Assert.assertEquals(listOf(inside), shownSurvivors(source))
    }
  }

  private val corpus: List<Pair<String, String>> = listOf(
    "un recinto" to "Testo\n\n$f\nx = $inside\n$f\n\n$outside",
    "un recinto con il linguaggio" to "Testo\n\n${f}py\nx = $inside\n$f\n\n$outside",
    "un recinto non chiuso" to "Testo $outside\n\n${f}py\nx = $inside\n$outside\nancora",
    "un recinto con la tilde" to "Testo\n\n~~~\nx = $inside\n~~~\n\n$outside",
    "la tilde con gli apici nella riga" to "~~~ `x`\ny = $inside\n~~~\n$outside",
    "recinti annidati: tilde in apici" to "$f\n~~~\nx = $inside\n~~~\n$f\n$outside",
    "recinti annidati: apici in tilde" to "~~~\n$f\nx = $inside\n$f\n~~~\n$outside",
    "un recinto da quattro apici" to "````\n$f\nx = $inside\n$f\n````\n$outside",
    "un recinto da quattro non chiuso da uno da tre" to "````\n$f\nx = $inside\n$f\n$outside",
    "un recinto rientrato" to "Testo:\n\n    $f\n    x = $inside\n    $f\n\n$outside",
    "tre apici e altri apici sulla stessa riga" to "${f}print(1)$f stampa\nx = $inside\n\n$outside",
    "tre apici e altri apici, poi un recinto vero" to "${f}print(1)$f stampa\n\n$f\nx = $inside\n$f\n$outside",
    "un codice in linea" to "Scrivi `$inside` poi $outside",
    "un codice in linea con due apici" to "Usa ``a`$inside`` e $outside",
    "un codice in linea su due righe" to "Usa `a\n$inside` e poi\n$outside",
    "un apice solo" to "Il tasto ` e poi $outside",
    "un apice solo, un paragrafo dopo" to "Un apice ` solo.\n\nAltro con ` un altro $outside",
    "un apice con la barra rovescia" to "Scrivi \\`prima $outside e dopo\\` fine",
    "un marcatore dentro lo spezzone e uno fuori" to "`$inside` $outside `$inside`",
    "un marcatore che contiene un codice" to "Guarda [[apri:a `b` c]] e $outside",
    "una citazione con un recinto chiuso" to "> $f\n> x = $inside\n> $f\n\n$outside",
    "una citazione con un recinto non chiuso" to "> ${f}py\n> x = $inside\n\nDopo $outside",
    "una citazione dentro una citazione" to "> > $f\n> > $inside\n> > $f\n> testo $outside",
    "una citazione con un apice per riga" to "> usa ` qui\n> poi $inside e ` la",
    "una citazione e un apice fuori" to "> usa ` qui\n\npoi $outside e ` la",
    "un elenco con un apice per voce" to "- usa ` qui\n- poi $outside e ` la",
    "un elenco numerato con un apice per voce" to "1. usa ` qui\n2. poi $outside e ` la",
    "una voce su piu righe" to "- usa ` qui\n  poi $inside e ` la",
    "un recinto sulla riga del numero" to "1. ${f}py\n   x = $inside\n   $f\n\n$outside",
    "un recinto sulla riga del numero, non chiuso, poi del testo" to "1. ${f}py\n   x = $inside\nDopo $outside",
    "un recinto sulla riga del trattino" to "- $f\n  x = $inside\n  $f\n$outside",
    "un recinto rientrato sotto una voce" to "- a\n  ${f}py\n  x = $inside\n  $f\n$outside",
    "un recinto in una voce figlia" to "- a\n  - ${f}py\n    x = $inside\n    $f\n$outside",
    "un numero diverso da uno dentro un paragrafo" to "testo ` qui\n3. poi $inside e ` la",
    "un uno dentro un paragrafo" to "testo ` qui\n1. poi $outside e ` la",
    "un titolo" to "# Titolo `a\nb` $outside",
    "un titolo con il codice" to "# Titolo `$inside`\nb $outside",
    "una tabella con gli spezzoni nelle celle" to "| a | b |\n|---|---|\n| `x | $outside` |",
    "una tabella con un codice in una cella" to "| a | b |\n|---|---|\n| `a$inside` | $outside |",
    "una riga con la barra verticale, senza tabella" to "a | `x | $inside` |",
    "gli a capo di Windows" to "Testo\r\n$f\r\nx = $inside\r\n$f\r\n$outside\r\n",
    "gli a capo di Windows, non chiuso" to "Testo\r\n${f}py\r\nx = $inside\r\n",
    "le emoji" to "Ciao \uD83D\uDC4B `[[apri:\uD83D\uDE00]]` [[apri:Citt\u00E0]]",
    "solo un marcatore" to outside,
    "tanti marcatori di tipi diversi" to "a [[apri:1]] b [[segue:2]] c [[conversazione:3]] d [[impostazioni:4]] e",
    "un marcatore dentro un altro" to "Testo\n\n[[segue:[[apri:X]]]]",
    "i chip del prompt di PampAI, dentro e fuori dal codice" to "Ecco `[[url:https://a.b/c]]` $outside [[luogo:nome]] [[promemoria]] `[[promemoria]]`\n\n$f\n[[luogo:nome]] [[promemoria]]\n$f",
    "i tipi dell'app, dentro e fuori dal codice" to "Ecco `[[radar]]` [[radar]] [[page:voti]] `[[page:voti]]`\n\n$f\n[[radar]] [[page:voti]]\n$f\n[[radar:Bologna]]",
    "una voce numerata dopo un paragrafo non apre un recinto" to "testo\n2) $f\n$outside",
    "una voce numerata dopo un paragrafo, con un apice solo prima" to "testo ` qui\n3. $f\n$inside",
    "una voce con la tabulazione dopo un apice" to "`\n\t- $inside`",
    "una voce con la tabulazione e tre apici" to "\t- $f\n$inside$f",
    "una voce numerata con la tabulazione" to "`\n\t1. $inside`",
    "una voce con del codice dopo il marcatore" to "- $outside `ls $inside`",
    "un valore vuoto" to "Vai [[apri:]] e $outside",
    "un testo vuoto" to "",
    "uno spezzone a cavallo di un recinto" to "`a\n$f\nx = $inside\n$f\nb` $outside",
  )

  @Test
  fun `gli stessi testi lasciano gli stessi marcatori, nel testo salvato e in quello mostrato`() {
    val diverging = corpus.filter { (_, text) -> savedSurvivors(text) != shownSurvivors(text) }.map { (name, text) ->
      "«$name»: salvato ${savedSurvivors(text)} mostrato ${shownSurvivors(text)} su ${text.replace("\r", "\\r").replace("\n", "\\n")}"
    }
    assertTrue("I due lettori si scostano:\n" + diverging.joinToString("\n"), diverging.isEmpty())
  }

  @Test
  fun `gli stessi testi lasciano gli stessi marcatori anche con i tipi dell'app`() {
    val diverging = corpus.filter { (_, text) -> savedSurvivors(text, appTypes) != shownSurvivors(text, appTypes) }.map { (name, text) ->
      "«$name»: salvato ${savedSurvivors(text, appTypes)} mostrato ${shownSurvivors(text, appTypes)} su ${text.replace("\r", "\\r").replace("\n", "\\n")}"
    }
    assertTrue("I due lettori si scostano con i tipi dell'app:\n" + diverging.joinToString("\n"), diverging.isEmpty())
    // E i tipi dell'app contano davvero: dentro il codice restano, fuori no.
    val text = "Ecco `[[radar]]` [[radar]] [[page:voti]]"
    assertTrue(ChipParser.parse(text, types = appTypes).text == "Ecco `[[radar]]`" && ChipParser.parse(text).text == text)
  }
}

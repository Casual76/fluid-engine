package dev.antigravity.fluidengine.ui.fluid

import java.io.File
import java.math.BigDecimal
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * R7 · C5 (Muse 5): la tabella degli spenti di `controlli.md` («Stato disattivato») elenca ogni opacità da spento del
 * codice.
 *
 * La scheda prometteva tre valori (0,4 · 0,38 · 0,5) per tre famiglie; il codice ne usava altri, non scritti: 0,38 anche
 * per lo stepper, la capsula d'azione, le voci di un menu liquido, la barra in alto e le azioni delle risposte; 0,35 per le
 * voci di un menu contestuale, i tasti di un avviso e le voci di una ruota; 0,3 per il segno di uno stepper a fondo corsa;
 * 0,42 per la Perla di Aria quando non si può chiamare; 0,45 per la barra di un trasferimento fermo; e 0,25 per le frecce
 * dell'ordine dei provider, il solo che non somigliava a nessun altro.
 *
 * Qui si leggono i sorgenti di tutti i moduli `engine-*` (senza i commenti) e si cercano le opacità da spento nei quattro
 * modi in cui il codice le scrive: `fluidDimmed(abilitato, 0.4f)` (anche `fluidAiDimmed`), una costante il cui nome dice
 * `Disabled`, `Unavailable` o `Dimmed`, `if (… enabled …) … else 0.35f`, e `… enabled … * 0.38f`. Ogni valore trovato
 * deve comparire in una riga della tabella. Un valore nuovo nel codice, o uno cambiato, fa cadere la prova finché la
 * scheda non lo dice.
 */
class R7c5DisabledOpacityTableTest {
  /** La cartella della repo: le prove girano dalla cartella del modulo, o dalla radice. */
  private val root: File = listOf(File(".."), File(".")).first { File(it, "settings.gradle").isFile || File(it, "settings.gradle.kts").isFile }

  private val card = File(root, "skill/fluid-engine/references/componenti/controlli.md")

  private fun withoutComments(text: String): String {
    val block = Regex("""(?s)/\*.*?\*/""").replace(text) { m -> m.value.replace(Regex("""[^\n]"""), " ") }
    return Regex("""(?m)(?<!:)//.*$""").replace(block, "")
  }

  /** Un valore del codice (`0.38`, `.45`) come lo scrive la scheda: `0,38`. */
  private fun italian(value: String): String = BigDecimal(value).stripTrailingZeros().toPlainString().replace('.', ',')

  private val patterns = listOf(
    "fluidDimmed" to Regex("""fluid(?:Ai)?Dimmed\(\s*[^,()]+(?:\([^()]*\))?[^,()]*,\s*(\d*\.\d+)f\s*\)"""),
    "costante" to Regex("""const val\s+\w*(?:Disabled|Unavailable|Dimmed)\w*\s*(?::\s*Float)?\s*=\s*(\d*\.\d+)f"""),
    "se abilitato, altrimenti" to Regex("""\benabled\b[^\n]*?\belse\s+(?:[A-Za-z_.]+\s*\.copy\(alpha = [^)]*?\*\s*)?(\d*\.\d+)f"""),
    "abilitato per" to Regex("""\benabled\b[^\n]*?\*\s*(\d*\.\d+)f"""),
    "paint dell'archivio" to Regex("""Paint\(\)\.apply \{ alpha = (\d*\.\d+)f \}"""),
  )

  /** Le opacità da spento del codice: valore (come lo scrive la scheda) → dove sta. */
  private fun inCode(): Map<String, List<String>> {
    val found = sortedMapOf<String, MutableList<String>>()
    val modules = root.listFiles { f -> f.isDirectory && f.name.startsWith("engine-") }.orEmpty().sortedBy { it.name }
    for (module in modules) {
      val src = File(module, "src/main/kotlin")
      if (!src.isDirectory) continue
      for (file in src.walkTopDown().filter { it.isFile && it.extension == "kt" }) {
        val text = withoutComments(file.readText())
        for ((_, pattern) in patterns) {
          for (m in pattern.findAll(text)) {
            val line = text.substring(0, m.range.first).count { it == '\n' } + 1
            found.getOrPut(italian(m.groupValues[1])) { ArrayList() } += "${module.name}/${file.name}:$line"
          }
        }
      }
    }
    return found
  }

  /** I valori scritti nelle righe della tabella «opacità da spento» (l'ultima colonna delle righe, senza l'intestazione). */
  private fun inCard(): Set<String> {
    val lines = card.readText().lines()
    val start = lines.indexOfFirst { it.trim().startsWith("### Stato disattivato") }
    assertTrue("la scheda non ha più la sezione «Stato disattivato»", start >= 0)
    val table = lines.drop(start + 1).takeWhile { !it.startsWith("###") }.filter { it.trim().startsWith("|") }
    return table.drop(2).flatMap { row -> Regex("""\b0,\d+\b""").findAll(row.trim().trim('|').substringAfterLast('|')).map { it.value }.toList() }.toSet()
  }

  @Test fun theCardListsEveryDisabledOpacityOfTheCode() {
    assumeTrue("la scheda non c'è (le prove girano fuori dalla repo dell'engine)", card.isFile)
    val code = inCode()
    val table = inCard()
    println("R7-C5 spenti: nel codice ${code.keys}, nella tabella $table")
    assertTrue("la scansione non ha trovato le opacità del codice (cartella: ${root.absolutePath})", code.size >= 3)
    val missing = code.filterKeys { it !in table }
    assertTrue(
      "valori da spento nel codice che la tabella di controlli.md («Stato disattivato») non elenca:\n" +
        missing.entries.joinToString("\n") { (value, where) -> "  $value  ${where.joinToString(", ")}" },
      missing.isEmpty(),
    )
  }
}

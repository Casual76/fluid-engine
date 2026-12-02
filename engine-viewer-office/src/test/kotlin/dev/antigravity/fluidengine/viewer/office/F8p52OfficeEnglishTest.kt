package dev.antigravity.fluidengine.viewer.office

import java.lang.reflect.Modifier
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.52 · Le parole della famiglia Office in inglese ([FluidOfficeStrings.english]), tutte, con le licenze; senza
 * passare niente resta l'italiano di prima.
 */
class F8p52OfficeEnglishTest {

  @Suppress("UNCHECKED_CAST")
  private fun call(f: Any, vararg a: Any?): String = when (a.size) {
    1 -> (f as (Any?) -> Any?)(a[0])
    2 -> (f as (Any?, Any?) -> Any?)(a[0], a[1])
    3 -> (f as (Any?, Any?, Any?) -> Any?)(a[0], a[1], a[2])
    else -> error("troppi argomenti: ${a.size}")
  }.toString()

  /** Tutte le parole di una lista, lette per riflessione: i gruppi si aprono, le funzioni vogliono il loro campione. */
  private fun words(set: Any, samples: Map<String, (Any) -> String>, prefix: String = ""): Map<String, String> = buildMap {
    for (field in set.javaClass.declaredFields.filter { !Modifier.isStatic(it.modifiers) }) {
      field.isAccessible = true
      val value = field.get(set)
      val key = prefix + field.name
      when {
        value is String -> put(key, value)
        value is Function<*> -> put(key, (samples[key] ?: error("$key è una funzione senza campione"))(value))
        value != null && value.javaClass.name.startsWith("dev.antigravity.") -> putAll(words(value, samples, "$key."))
        else -> error("$key: tipo non previsto (${value?.javaClass})")
      }
    }
  }

  /** Nessun campo dell'inglese resta uguale all'italiano, salvo [neutral] (la stessa parola nelle due lingue). */
  private fun assertTranslated(label: String, italian: Map<String, String>, english: Map<String, String>, neutral: Set<String>) {
    assertEquals("$label: gli stessi campi nelle due lingue", italian.keys, english.keys)
    val same = italian.filter { (key, value) -> english.getValue(key) == value && key !in neutral }.keys
    assertTrue("$label: rimaste in italiano: $same", same.isEmpty())
    val gone = neutral.filter { italian[it] == null || italian[it] != english[it] }
    assertTrue("$label: eccezioni che non servono: $gone", gone.isEmpty())
    assertTrue("$label: campi vuoti", english.filterValues { it.isBlank() }.isEmpty())
    val marks = english.filterValues { value -> value.any { it in "«»àèìòù" } }
    assertTrue("$label: segni dell'italiano nell'inglese: $marks", marks.isEmpty())
  }

  private val samples1: Map<String, (Any) -> String> = mapOf(
    "sameMetrics" to { f -> call(f, "x") },
    "approximateMetrics" to { f -> call(f, "x") },
    "pageCount" to { f -> call(f, 1) + "|" + call(f, 3) },
    "sheetCount" to { f -> call(f, 1) + "|" + call(f, 3) },
    "wordCount" to { f -> call(f, "x") },
    "slideCount" to { f -> call(f, 1) + "|" + call(f, 3) },
    "slide" to { f -> call(f, 1) + "|" + call(f, 3) },
    "chartTitled" to { f -> call(f, "x") },
    "placeholder" to { f -> call(f, "x") },
    "geometry" to { f -> call(f, "x") },
    "wordBlock" to { f -> call(f, "x") },
    "formatLocale" to { f -> call(f, Locale.ITALY) },
    "errors.missingPart" to { f -> call(f, "x") },
    "errors.fileTooLarge" to { f -> call(f, 1L) + "|" + call(f, 3L) },
    "errors.missingSheet" to { f -> call(f, "x") },
  )

  @Test fun `le parole di Office in inglese campo per campo`() {
    assertTranslated(
      "FluidOfficeStrings", words(FluidOfficeStrings(), samples1), words(FluidOfficeStrings.english(), samples1),
      neutral = setOf("slide"),
    )
  }


  @Test fun `l'italiano di serie non cambia`() {
    val italian = FluidOfficeStrings()
    assertEquals(
      listOf("Documento Word", "Documento OpenDocument", "Documento RTF", "Cartella Excel", "Foglio OpenDocument",
        "Presentazione PowerPoint", "Presentazione OpenDocument", "Titolo", "Autore", "Creato", "Modificato", "Parole"),
      listOf(italian.word, italian.openDocumentText, italian.rtf, italian.excel, italian.openDocumentSheet,
        italian.powerPoint, italian.openDocumentPresentation, italian.title, italian.author, italian.created,
        italian.modified, italian.wordsLabel),
    )
    assertEquals("1 pagina", italian.pageCount(1))
    assertEquals("3 fogli", italian.sheetCount(3))
    assertEquals("1 parola", italian.wordCount("1"))
    assertEquals(Locale.ITALY, italian.formatLocale(Locale.ITALY))
    assertEquals(Locale.GERMANY, italian.formatLocale(Locale.GERMANY))
    val english = FluidOfficeStrings.english()
    assertEquals(Locale.UK, english.formatLocale(Locale.UK))
    assertEquals(Locale.US, english.formatLocale(Locale.ITALY))
  }

  private val italianWords = setOf("e", "o", "dei", "del", "della", "di", "dentro", "contributori", "altri", "il", "la", "le", "i", "per", "nel", "nei")

  @Test fun `le licenze in inglese hanno le stesse opere e nessuna parola italiana`() {
    assertEquals(FluidOfficeLicensesItalian.map { it.url }, FluidOfficeLicensesEnglish.map { it.url })
    for ((italian, english) in FluidOfficeLicensesItalian.zip(FluidOfficeLicensesEnglish)) {
      assertTrue("${italian.name}: la descrizione resta in italiano", italian.role != english.role)
      val text = listOf(english.name, english.author, english.licence, english.role).joinToString(" ")
      val left = text.split(Regex("[^\\p{L}'’]+")).filter { it in italianWords }
      assertTrue("${english.name}: parole italiane rimaste $left in «$text»", left.isEmpty())
    }
  }
}

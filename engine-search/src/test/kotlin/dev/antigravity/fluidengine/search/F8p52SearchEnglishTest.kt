package dev.antigravity.fluidengine.search

import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.52 · Le parole delle pagine di engine-search in inglese ([FluidSearchLabels.english],
 * [FluidPampaSearchLabels.english]); senza passare niente resta l'italiano di prima.
 */
class F8p52SearchEnglishTest {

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

  @Test fun `le parole della ricerca in inglese campo per campo`() {
    assertTranslated(
      "FluidSearchLabels", words(FluidSearchLabels(), emptyMap()), words(FluidSearchLabels.english(), emptyMap()),
      neutral = emptySet(),
    )
  }

  @Test fun `le parole della ricerca Pampa in inglese campo per campo`() {
    assertTranslated(
      "FluidPampaSearchLabels", words(FluidPampaSearchLabels(), emptyMap()), words(FluidPampaSearchLabels.english(), emptyMap()),
      neutral = emptySet(),
    )
  }


  @Test fun `senza passare niente resta l'italiano di prima`() {
    val search = FluidSearchLabels()
    assertEquals(
      listOf("%d risultati", "1 risultato", "Nessun risultato per «%s»", "Risultati per %1\$s · cercato anche «%2\$s»",
        "per significato", "Tipo", "Cerco…", "Impossibile cercare adesso"),
      listOf(search.results, search.oneResult, search.noResults, search.corrected, search.byMeaning, search.kinds,
        search.searching, search.failed),
    )
    val pampa = FluidPampaSearchLabels()
    assertEquals(
      listOf("Cerca in Pampa", "Cercato sul telefono, in %d app", "Cerco in %d app…", "%s è bloccata",
        "Aprila per vedere i risultati", "Non hanno risposto: %s", "Nessun risultato per «%s» nelle app Pampa", "per significato"),
      listOf(pampa.prompt, pampa.searchedIn, pampa.searching, pampa.locked, pampa.unlock, pampa.noAnswer, pampa.none,
        pampa.byMeaning),
    )
  }

  @Test fun `le frasi inglesi con i numeri e i nomi`() {
    val search = FluidSearchLabels.english()
    assertEquals("12 results", String.format(search.results, 12))
    assertTrue("tea" in String.format(search.corrected, "tea", "teh") && "teh" in String.format(search.corrected, "tea", "teh"))
    val pampa = FluidPampaSearchLabels.english()
    assertEquals("Searched on this phone (apps: 1)", String.format(pampa.searchedIn, 1))
    assertEquals("Notes is locked", String.format(pampa.locked, "Notes"))
  }
}

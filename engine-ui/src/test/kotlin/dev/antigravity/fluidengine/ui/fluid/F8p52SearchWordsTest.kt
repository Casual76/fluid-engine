package dev.antigravity.fluidengine.ui.fluid

import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.52 · Le parole della ricerca e dei filtri di engine-ui in inglese, tutte, e il giro da [FluidLabels]; senza
 * passare niente resta l'italiano di prima.
 */
class F8p52SearchWordsTest {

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
    "counterSpoken" to { f -> call(f, 1, 1) + "|" + call(f, 3, 3) },
    "tokensGathered" to { f -> call(f, 1) + "|" + call(f, 3) },
  )

  @Test fun `la ricerca in inglese campo per campo`() {
    assertTranslated(
      "FluidSearchLabels", words(FluidSearchLabels(), samples1), words(FluidSearchLabels.english(), samples1),
      neutral = emptySet(),
    )
  }

  @Test fun `i filtri in inglese campo per campo`() {
    assertTranslated(
      "FluidFilterLabels", words(FluidFilterLabels(), emptyMap()), words(FluidFilterLabels.english(), emptyMap()),
      neutral = setOf("activeCount"),
    )
  }


  @Test fun `le parole italiane di serie non cambiano`() {
    val search = FluidSearchLabels()
    assertEquals(
      listOf("Cerca", "Cancella", "Chiudi la ricerca", "Risultato precedente", "Risultato successivo", "Nessun risultato",
        "Invia", "Messaggio", "Nota", "Chiedi all'assistente", "Trova nella pagina", "Dettatura", "Interrompi", "Togli",
        "scelto: cancella di nuovo per toglierlo"),
      listOf(search.search, search.clear, search.close, search.previous, search.next, search.noResults, search.send,
        search.message, search.note, search.assistant, search.findInPage, search.dictate, search.stop, search.tokenRemove,
        search.tokenSelected),
    )
    assertEquals("3 di 12", search.counterSpoken(3, 12))
    assertEquals("altri 4", search.tokensGathered(4))
    val filters = FluidFilterLabels()
    assertEquals(
      listOf("Filtri", "Altro", "%1\$s · %2\$d", "attivi: %1\$d", "Qualsiasi", "Rimuovi dai recenti", "Nessun risultato"),
      listOf(filters.filters, filters.more, filters.activeCount, filters.activeSpoken, filters.anyValue,
        filters.removeRecent, filters.noResults),
    )
    assertEquals("Cerca", FluidLabels().search.search)
    assertEquals("Filtri", FluidLabels().filters.filters)
  }

  @Test fun `FluidLabels in inglese porta la ricerca e i filtri`() {
    val labels = FluidLabels.english()
    assertEquals("Find on Page", labels.search.findInPage)
    assertEquals("3 of 12", labels.search.counterSpoken(3, 12))
    assertEquals("4 more", labels.search.tokensGathered(4))
    assertEquals("Filters", labels.filters.filters)
    assertEquals("active: 2", String.format(labels.filters.activeSpoken, 2))
  }

  @Test fun `il segnaposto di un preset segue la lingua e quello dell'app vince`() {
    val english = FluidSearchLabels.english()
    val italian = FluidSearchLabels()
    val message = FluidSearchSpec.message("", {}, {})
    val note = FluidSearchSpec.note("", {})
    val assistant = FluidSearchSpec.assistant("", {}, {})
    val find = FluidSearchSpec.findInPage("", {}, FluidSearchNavigation(0, 0, {}, {}), active = true, onActiveChange = {})
    // Chi legge `prompt` trova la parola italiana di prima.
    assertEquals(listOf("Messaggio", "Nota", "Chiedi all'assistente", "Trova nella pagina"),
      listOf(message, note, assistant, find).map { it.prompt })
    assertEquals(listOf("Messaggio", "Nota", "Chiedi all'assistente", "Trova nella pagina"),
      listOf(message, note, assistant, find).map { fluidSearchPresetPrompt(it, italian) })
    assertEquals(listOf("Message", "Note", "Ask the assistant", "Find on Page"),
      listOf(message, note, assistant, find).map { fluidSearchPresetPrompt(it, english) })
    // Una copia del preset (per esempio col testo nuovo) lo tiene.
    assertEquals("Message", fluidSearchPresetPrompt(message.copy(query = "ciao"), english))
    // Il segnaposto dell'app vince, anche se e' la stessa parola di serie.
    val own = FluidSearchSpec.message("", {}, {}, prompt = "Messaggio")
    assertEquals("Messaggio", fluidSearchPresetPrompt(own, english))
    // La ricerca semplice non ha un segnaposto suo: lo mette chi disegna il campo.
    assertNull(fluidSearchPresetPrompt(FluidSearchSpec.search("", {}), english))
  }
}

package dev.antigravity.fluidengine.viewer.ocr

import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** F8.49 · E-34 di Pampa Archive: le parole di «Leggi testo» in inglese ([FluidLiveTextStrings.english]), tutte. */
class F8p49LiveTextEnglishTest {

  @Suppress("UNCHECKED_CAST")
  private fun one(f: Any, a: Any?) = (f as (Any?) -> String)(a)

  private val samples: Map<String, (Any) -> String> = mapOf(
    "lines" to { f -> "${one(f, 1)}|${one(f, 3)}" },
    "selection" to { f -> one(f, "ciao") },
  )

  private fun words(set: Any): Map<String, String> = set.javaClass.declaredFields
    .filter { !Modifier.isStatic(it.modifiers) }
    .associate { field ->
      field.isAccessible = true
      val value = field.get(set)
      field.name to when (value) {
        is String -> value
        is Function<*> -> (samples[field.name] ?: error("${field.name} è una funzione senza campione"))(value)
        else -> error("${field.name}: tipo non previsto (${value?.javaClass})")
      }
    }

  @Test fun `le parole di Leggi testo in inglese non lasciano campi italiani`() {
    val italian = words(FluidLiveTextStrings())
    val english = words(FluidLiveTextStrings.english())
    assertEquals(italian.keys, english.keys)
    val untranslated = italian.filter { (key, value) -> english.getValue(key) == value }.keys
    assertTrue("rimaste in italiano: $untranslated", untranslated.isEmpty())
    assertTrue(english.values.none { it.isBlank() })
  }
}

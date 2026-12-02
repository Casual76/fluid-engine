package dev.antigravity.fluidengine.viewer.data

import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.49 · E-34 di Pampa Archive: le parole delle pagine della famiglia «data» in inglese ([FluidDataStrings.english]),
 * tutte, lette per riflessione, coi numeri scritti all'inglese. I gruppi di F8.52 e la Locale hanno la loro prova
 * (`F8p52DataEnglishTest`).
 */
class F8p49DataEnglishTest {

  @Suppress("UNCHECKED_CAST")
  private fun one(f: Any, a: Any?) = (f as (Any?) -> String)(a)

  @Suppress("UNCHECKED_CAST")
  private fun two(f: Any, a: Any?, b: Any?) = (f as (Any?, Any?) -> String)(a, b)

  @Suppress("UNCHECKED_CAST")
  private fun three(f: Any, a: Any?, b: Any?, c: Any?) = (f as (Any?, Any?, Any?) -> String)(a, b, c)

  private val samples: Map<String, (Any) -> String> = mapOf(
    "showMore" to { f -> two(f, 100, 1_250) },
    "truncated" to { f -> one(f, 100_000) },
    "remoteBlocked" to { f -> "${one(f, 1)}|${one(f, 3)}" },
    "chapter" to { f -> three(f, 2, 5, 40) },
    "textSizeStep" to { f -> one(f, 115) },
  )

  private val same = setOf("cc", "textSizeStep")

  private fun words(set: Any): Map<String, String> = set.javaClass.declaredFields
    .filter { !Modifier.isStatic(it.modifiers) }
    .filterNot { it.name == "formatLocale" || it.type.name.startsWith("dev.antigravity.") }
    .associate { field ->
      field.isAccessible = true
      val value = field.get(set)
      field.name to when (value) {
        is String -> value
        is Function<*> -> (samples[field.name] ?: error("${field.name} è una funzione senza campione"))(value)
        else -> error("${field.name}: tipo non previsto (${value?.javaClass})")
      }
    }

  @Test fun `le parole dei dati in inglese non lasciano campi italiani`() {
    val italian = words(FluidDataStrings())
    val english = words(FluidDataStrings.english())
    assertEquals(italian.keys, english.keys)
    val untranslated = italian.filter { (key, value) -> english.getValue(key) == value && key !in same }.keys
    assertTrue("rimaste in italiano: $untranslated", untranslated.isEmpty())
    assertTrue(english.values.none { it.isBlank() })
    assertEquals("Show 100 more · 100 of 1,250", english.getValue("showMore"))
    assertEquals("The file goes on: the first 100,000 values are shown", english.getValue("truncated"))
  }
}

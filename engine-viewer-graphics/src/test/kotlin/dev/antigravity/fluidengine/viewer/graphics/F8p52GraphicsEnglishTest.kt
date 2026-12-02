package dev.antigravity.fluidengine.viewer.graphics

import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.52 · Le parole della famiglia grafica in inglese ([FluidGraphicsStrings.english]), tutte, con le licenze; senza
 * passare niente resta l'italiano di prima.
 */
class F8p52GraphicsEnglishTest {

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
    "colorMode" to { f -> call(f, 1) + "|" + call(f, 3) },
    "bitsPerChannel" to { f -> call(f, 1) + "|" + call(f, 3) },
    "fonts.tables" to { f -> call(f, 1) + "|" + call(f, 3) },
    "fonts.collectionFont" to { f -> call(f, 1) + "|" + call(f, 3) },
    "fonts.fontOfCount" to { f -> call(f, 1, 1) + "|" + call(f, 3, 3) },
    "fonts.fixedValue" to { f -> call(f, "x") },
    "errors.tooManyPixels" to { f -> call(f, 1L) + "|" + call(f, 3L) },
  )

  @Test fun `le parole della grafica in inglese campo per campo`() {
    assertTranslated(
      "FluidGraphicsStrings", words(FluidGraphicsStrings(), samples1), words(FluidGraphicsStrings.english(), samples1),
      neutral = setOf("colorBitmap", "iso", "fonts.no", "fonts.copyright", "fonts.devanagari", "fonts.kana", "fonts.han", "fonts.hangul"),
    )
  }


  private val italianWords = setOf("e", "o", "dei", "del", "della", "di", "dentro", "contributori", "altri", "il", "la", "le", "i", "per", "nel", "nei")

  @Test fun `le licenze in inglese hanno le stesse opere e nessuna parola italiana`() {
    assertEquals(FluidGraphicsViewerLicensesItalian.map { it.url }, FluidGraphicsViewerLicensesEnglish.map { it.url })
    for ((italian, english) in FluidGraphicsViewerLicensesItalian.zip(FluidGraphicsViewerLicensesEnglish)) {
      assertTrue("${italian.name}: la descrizione resta in italiano", italian.role != english.role)
      val text = listOf(english.name, english.author, english.licence, english.role).joinToString(" ")
      val left = text.split(Regex("[^\\p{L}'’]+")).filter { it in italianWords }
      assertTrue("${english.name}: parole italiane rimaste $left in «$text»", left.isEmpty())
    }
  }
}

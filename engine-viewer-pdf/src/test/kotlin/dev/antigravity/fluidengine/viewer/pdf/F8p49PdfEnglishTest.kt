package dev.antigravity.fluidengine.viewer.pdf

import java.lang.reflect.Modifier
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * F8.49 · E-34 di Pampa Archive: le parole del PDF in inglese ([FluidPdfStrings.english]), tutte, e il nome del tipo che
 * la famiglia prende da quelle in uso.
 */
class F8p49PdfEnglishTest {
  private val locale = Locale.getDefault()

  @Before fun italianPhone() {
    Locale.setDefault(Locale.ITALY)
    followLanguage()
  }

  @After fun restore() {
    Locale.setDefault(locale)
    followLanguage()
  }

  /**
   * F8.53 · Toglie le parole date «dall'app»: dalla F8.53 [FluidPdfStrings.current] segue la lingua finché nessuno lo
   * assegna, e rimettere il valore letto prima lo renderebbe fisso per le prove dopo.
   */
  private fun followLanguage() {
    FluidPdfStrings::class.java.getDeclaredField("explicit").apply { isAccessible = true }.set(null, null)
  }

  @Suppress("UNCHECKED_CAST")
  private fun one(f: Any, a: Any?) = (f as (Any?) -> String)(a)

  private val samples: Map<String, (Any) -> String> = mapOf(
    "versionValue" to { f -> one(f, "1.7") },
    "date" to { f -> one(f, 1_795_000_000_000L) },
  )

  private val same = setOf("versionValue", "notEncrypted")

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

  @Test fun `le parole del PDF in inglese non lasciano campi italiani`() {
    val italian = words(FluidPdfStrings())
    val english = words(FluidPdfStrings.english())
    assertEquals(italian.keys, english.keys)
    val untranslated = italian.filter { (key, value) -> english.getValue(key) == value && key !in same }.keys
    assertTrue("rimaste in italiano: $untranslated", untranslated.isEmpty())
    assertTrue(english.values.none { it.isBlank() })
    // La data di un telefono italiano si scrive comunque in inglese.
    assertTrue(english.getValue("date"), english.getValue("date").contains("November"))
  }

  @Test fun `il nome del tipo del PDF segue le parole in uso`() {
    assertEquals("Documento PDF", FluidPdfFamily().types.single().label)
    FluidPdfStrings.current = FluidPdfStrings.english()
    assertEquals("PDF Document", FluidPdfFamily().types.single().label)
  }
}

package dev.antigravity.fluidengine.auth

import java.lang.reflect.Modifier
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.53 · Le parole delle passkey e delle password: l'inglese completo campo per campo, `of(lingua)`, e la frase di serie
 * di un esito nella lingua del processo (`Locale.getDefault()`: `phrase` è una funzione pura). Una prova JVM pura: la
 * lingua la fissa la prova. (engine-auth non è nella galleria, per questo non sta in `F8p53WordsEnglishTest`.)
 *
 * `of` si cerca per riflessione: sulla base (c4a27e6 + F8.49) non c'era, e la frase di serie era italiana in ogni lingua.
 */
class F8p53AuthWordsTest {
  private val before: Locale = Locale.getDefault()

  @After fun restore() = Locale.setDefault(before)

  private fun strings(labels: FluidAuthLabels): Map<String, String> = FluidAuthLabels::class.java.declaredFields
    .filter { !Modifier.isStatic(it.modifiers) }
    .associate { it.isAccessible = true; it.name to it.get(labels) as String }

  @Test fun `l'inglese non lascia campi italiani`() {
    val italian = strings(FluidAuthLabels())
    val english = strings(FluidAuthLabels.english())
    assertEquals(italian.keys, english.keys)
    val same = italian.filter { (key, value) -> english.getValue(key) == value }.keys
    assertTrue("rimasti in italiano: $same", same.isEmpty())
    assertTrue(english.values.none { it.isBlank() })
  }

  @Test fun `of da le due lingue`() {
    val language = Class.forName("dev.antigravity.fluidengine.foundation.FluidLanguage")
    val companion = FluidAuthLabels::class.java.getField("Companion").get(null)
    val of = companion.javaClass.getMethod("of", language)
    assertEquals(FluidAuthLabels(), of.invoke(companion, language.getField("Italian").get(null)))
    assertEquals(FluidAuthLabels.english(), of.invoke(companion, language.getField("English").get(null)))
  }

  @Test fun `telefono in francese - la frase di serie e' inglese`() {
    Locale.setDefault(Locale.FRANCE)
    assertEquals(FluidAuthLabels.english().cancelled, AuthResult.Cancelled.phrase())
    assertEquals(FluidAuthLabels.english().noPassword, AuthResult.NoCredential.phrase(password = true))
    Locale.setDefault(Locale.ITALY)
    assertEquals(FluidAuthLabels().cancelled, AuthResult.Cancelled.phrase())
    // Le parole dell'app vincono.
    assertEquals("Chiuso", AuthResult.Cancelled.phrase(FluidAuthLabels(cancelled = "Chiuso")))
  }
}

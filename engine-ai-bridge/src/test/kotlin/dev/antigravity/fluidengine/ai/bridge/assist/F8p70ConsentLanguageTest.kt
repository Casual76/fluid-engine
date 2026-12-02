package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.foundation.FluidLanguage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * F8.70 · La domanda del sì di PampAI ([AiAssistConsent.Step.Ask]) segue la lingua, come le altre parole dell'engine
 * (F8.53): l'italiano su un telefono in italiano, l'inglese negli altri casi. Prima era sempre italiana, anche nei due rami
 * nuovi della tastiera (F8.63, F8.64). L'italiano non cambia; cosa vuol dire ogni tasto nemmeno.
 */
class F8p70ConsentLanguageTest {
  private val before = Locale.getDefault()

  @After fun restore() = Locale.setDefault(before)

  private fun ask(askApp: Boolean = true, askPage: Boolean = false, askFile: Boolean = false, history: Boolean = false, dictation: Boolean = false) =
    AiAssistConsent.Step.Ask("dev.prova", "Prova", askApp, askPage, askFile, keepDays = 7, history = history, dictation = dictation)

  /** Un caso per ramo della domanda. */
  private val all = listOf(
    ask(history = true, dictation = true),
    ask(history = true),
    ask(askFile = true),
    ask(askApp = false, askFile = true),
    ask(askPage = true),
    ask(),
    ask(askApp = false, askPage = true),
  )

  @Test fun `ogni ramo ha la sua domanda inglese, senza parole italiane`() {
    val english = all.map { it.question(FluidLanguage.English) }
    assertEquals("un testo per ramo", all.size, english.toSet().size)
    english.forEach { q ->
      assertTrue(q, q.startsWith("Prova wants to"))
      assertTrue(q, q.endsWith("Allow?"))
      listOf("vuole", "Consenti", "la tua chiave", "fornitore", "«").forEach { assertFalse("«$it» in: $q", q.contains(it)) }
    }
    assertTrue(english[2], english[2].contains("up to 7 days"))
    assertTrue(english[0], english[0].contains("PampAI deletes the audio"))
  }

  @Test fun `in italiano la domanda e i tasti sono quelli di prima`() {
    assertEquals(
      "Prova vuole usare Aria. Il testo che le mandi va al servizio di IA scelto in PampAI, con la tua chiave, e quel " +
        "servizio può avere regole sue di conservazione. In PampAI restano solo le chat di «Chiedi ad Aria», per " +
        "continuarle lì; correzioni, traduzioni e il resto non restano. Consenti?",
      ask(history = true).question(FluidLanguage.Italian),
    )
    assertEquals(listOf("Consenti", "Senza la pagina", "Non consentire"), ask(askPage = true).choices(FluidLanguage.Italian).map { it.label })
    assertEquals(listOf("Allow", "Without the Page", "Don't Allow"), ask(askPage = true).choices(FluidLanguage.English).map { it.label })
    // Cambia solo l'etichetta: cosa vuol dire ogni tasto resta lo stesso.
    all.forEach { a ->
      assertEquals(a.choices(FluidLanguage.Italian).map { it.copy(label = "") }, a.choices(FluidLanguage.English).map { it.copy(label = "") })
    }
  }

  @Test fun `di serie la lingua del processo - inglese su un telefono francese, italiano su uno italiano`() {
    Locale.setDefault(Locale.FRANCE)
    all.forEach { assertEquals(it.question(FluidLanguage.English), it.question) }
    assertEquals(listOf("Allow", "Don't Allow"), ask().choices.map { it.label })
    Locale.setDefault(Locale.ITALY)
    all.forEach { assertEquals(it.question(FluidLanguage.Italian), it.question) }
    assertEquals(listOf("Consenti", "Non consentire"), ask().choices.map { it.label })
  }
}

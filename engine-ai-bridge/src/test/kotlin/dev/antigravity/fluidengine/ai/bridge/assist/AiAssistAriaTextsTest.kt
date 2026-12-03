package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.foundation.FluidLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F9.11 · La scelta di Alessio del 27/11/2026: «PampAI è l'app, Aria è il chatbot». Nei testi per la persona
 * l'assistente che parla o agisce si chiama **Aria** («Aria non ha risposto in tempo», «vuole usare Aria»); dove si
 * parla dell'**app** da installare, aggiornare o aprire resta PampAI («Installa PampAI», «PampAI non c'è»).
 *
 * F9.11b · Le risposte di Alessio del 28/11: anche le frasi del permesso sono di Aria («Aria non è autorizzata per
 * quest'app», «Per mandare la pagina ad Aria serve il tuo sì»).
 */
class AiAssistAriaTextsTest {

  private fun error(code: String, needs: Set<String> = emptySet(), reason: String? = null, retry: Long? = null) =
    AiAssistError(code, retryAfterMillis = retry, reason = reason, needs = needs)

  /** I testi in cui l'assistente agisce: cominciano con Aria o la nominano, mai PampAI come chi risponde. */
  private val assistantActs = listOf(
    error(AiAssistError.ConsentRequired, needs = setOf(AiAssistError.NeedsApp)),
    error(AiAssistError.Busy, retry = 30_000),
    error(AiAssistError.TooLarge),
    error(AiAssistError.Timeout),
    error(AiAssistError.Interrupted),
    error(AiAssistError.Failed),
    error(AiAssistError.NotReady, reason = "aggiungi una chiave"),
    // F9.11b: il permesso è di Aria.
    error(AiAssistError.NotAuthorized),
    error(AiAssistError.ConsentRequired, needs = setOf(AiAssistError.NeedsPage)),
  )

  /** I testi sull'app: l'app si installa, si aggiorna, c'è o non c'è. */
  private val aboutTheApp = listOf(
    error(AiAssistError.NotInstalled),
    error(AiAssistError.NeedsUpdate),
  )

  @Test fun `in italiano l'assistente che risponde, aspetta o si ferma e' Aria`() {
    assistantActs.forEach { e ->
      val text = AiAssistTexts.message(e, "it")
      assertTrue("${e.code}: «$text» dice Aria", text.contains("Aria"))
      assertFalse("${e.code}: «$text» non fa rispondere PampAI", text.contains("PampAI"))
    }
    assertEquals("Aria non ha risposto in tempo", AiAssistTexts.message(error(AiAssistError.Timeout), "it"))
    assertEquals("Aria si è fermata", AiAssistTexts.message(error(AiAssistError.Interrupted), "it"))
    assertEquals("Il testo è troppo lungo per Aria", AiAssistTexts.message(error(AiAssistError.TooLarge), "it"))
    assertEquals("Per usare Aria da quest'app serve il tuo sì", AiAssistTexts.message(error(AiAssistError.ConsentRequired, setOf(AiAssistError.NeedsApp)), "it"))
    assertEquals("Aria è occupata: riprova fra 30 secondi", AiAssistTexts.message(error(AiAssistError.Busy, retry = 30_000), "it"))
    assertEquals("Aria non è riuscita a rispondere", AiAssistTexts.message(error(AiAssistError.Failed), "it"))
  }

  @Test fun `F9_11b - il permesso e' di Aria, in italiano e in inglese`() {
    assertEquals("Aria non è autorizzata per quest'app", AiAssistTexts.message(error(AiAssistError.NotAuthorized), "it"))
    assertEquals("Aria isn't authorized for this app", AiAssistTexts.message(error(AiAssistError.NotAuthorized), "en"))
    assertEquals("Per mandare la pagina ad Aria serve il tuo sì", AiAssistTexts.message(error(AiAssistError.ConsentRequired, setOf(AiAssistError.NeedsPage)), "it"))
    assertEquals("Sending this page to Aria needs your OK", AiAssistTexts.message(error(AiAssistError.ConsentRequired, setOf(AiAssistError.NeedsPage)), "en"))
    // Il tasto spento di un'app non autorizzata: la riga di Aria e nessuna azione (non si rivela altro).
    assertEquals(AiAssistEntry(false, "Aria non è autorizzata per quest'app"), AiAssistEntry.of(AiAssistStatus(false, error = error(AiAssistError.NotAuthorized)), "it"))
  }

  @Test fun `in inglese anche`() {
    assistantActs.forEach { e ->
      val text = AiAssistTexts.message(e, "en")
      assertTrue("${e.code}: «$text» says Aria", text.contains("Aria"))
      assertFalse("${e.code}: «$text»", text.contains("PampAI"))
    }
    assertEquals("Aria didn't answer in time", AiAssistTexts.message(error(AiAssistError.Timeout), "en"))
    assertEquals("Using Aria from this app needs your OK", AiAssistTexts.message(error(AiAssistError.ConsentRequired, setOf(AiAssistError.NeedsApp)), "en"))
  }

  @Test fun `senza chiave Aria non e' pronta, e la chiave si aggiunge aprendo PampAI`() {
    val entry = AiAssistEntry.of(AiAssistStatus(false, error = error(AiAssistError.NotReady)), "it")
    assertEquals("Aria non è pronta: apri PampAI e aggiungi una chiave", entry.note)
    assertEquals("Apri PampAI", entry.actionLabel)
    assertEquals("Aria isn't ready: open PampAI and add a key", AiAssistTexts.message(error(AiAssistError.NotReady), "en"))
  }

  @Test fun `dove si parla dell'app resta PampAI`() {
    aboutTheApp.forEach { e ->
      listOf("it", "en").forEach { lang ->
        val text = AiAssistTexts.message(e, lang)
        assertTrue("${e.code} ($lang): «$text» parla dell'app", text.contains("PampAI"))
        assertFalse("${e.code} ($lang): «$text»", text.contains("Aria"))
      }
    }
    assertEquals(listOf("Installa PampAI", "Aggiorna PampAI", "Apri PampAI"), listOf(AiAssistEntry.ActionInstall, AiAssistEntry.ActionUpdate, AiAssistEntry.ActionOpen).map { AiAssistTexts.action(it, "it") })
    assertEquals(listOf("Install PampAI", "Update PampAI", "Open PampAI"), listOf(AiAssistEntry.ActionInstall, AiAssistEntry.ActionUpdate, AiAssistEntry.ActionOpen).map { AiAssistTexts.action(it, "en") })
  }

  @Test fun `la spiegazione senza lo Store dice chi e' Aria e dove sta`() {
    val it = AiAssistTexts.installHint("it")
    assertTrue(it, it.startsWith("Aria, l'assistente delle app Pampa, sta nell'app PampAI"))
    assertTrue(it, it.contains("Installa prima Pampa Store, poi PampAI da lì."))
    val en = AiAssistTexts.installHint("en")
    assertTrue(en, en.startsWith("Aria, the assistant of the Pampa apps, lives in the PampAI app"))
  }

  @Test fun `il foglio del si' chiede di usare Aria e di mandarle la pagina`() {
    val host = AiAssistHost(executor = ScriptedExecutor { _, _ -> }, consents = InMemoryAiAssistConsentStore(), policy = Apps.policy)
    val consent = AiAssistConsent(host)
    val both = consent.begin(Apps.School, withPage = true) as AiAssistConsent.Step.Ask
    assertEquals(
      "Scuola vuole usare Aria e mandarle la pagina che hai davanti quando le chiedi qualcosa. " +
        "Le domande e la pagina vanno al tuo fornitore di IA, con la tua chiave. Consenti?",
      both.question(FluidLanguage.Italian),
    )
    val app = consent.begin(Apps.School) as AiAssistConsent.Step.Ask
    assertEquals(
      "Scuola vuole usare Aria: quando le chiedi qualcosa da Scuola, la domanda va ad Aria e al tuo fornitore di IA, con la tua chiave. Consenti?",
      app.question(FluidLanguage.Italian),
    )
    host.setAppConsent(Apps.School, AiAssistConsentState.Allowed)
    val page = consent.begin(Apps.School, withPage = true) as AiAssistConsent.Step.Ask
    assertEquals(
      "Scuola vuole mandare ad Aria la pagina che hai davanti quando le chiedi qualcosa. Il testo va al tuo fornitore di IA. Consenti?",
      page.question(FluidLanguage.Italian),
    )
    listOf(both, app, page).map { it.question(FluidLanguage.Italian) }.forEach { assertFalse(it, it.contains("PampAI")) }
  }

  @Test fun `nessun testo manda qualcosa a PampAI come se fosse l'assistente`() {
    val all = (assistantActs + aboutTheApp).flatMap { listOf(AiAssistTexts.message(it, "it"), AiAssistTexts.message(it, "en")) } +
      listOf(AiAssistTexts.installHint("it"), AiAssistTexts.installHint("en"))
    all.forEach { text ->
      assertFalse("«$text»", Regex("\\b(a|ad|to) PampAI\\b").containsMatchIn(text))
      assertFalse("«$text»: «ad» davanti ad Aria, non «a»", Regex("\\ba Aria\\b").containsMatchIn(text))
    }
  }
}

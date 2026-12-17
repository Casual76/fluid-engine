package dev.antigravity.fluidengine.ai.bridge.assist

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** R39-AB · Una scelta fatta mentre PampAI apre i suoi archivi non si perde in silenzio: chi la mostra lo sa. */
class R39ABChoicesTest {
  private val applied = AiAssistChoiceOutcome.Applied
  private val notReady = AiAssistChoiceOutcome.NotReady
  private val stale = AiAssistChoiceOutcome.Stale

  private fun RecoveryRig.deferred(store: AiAssistConsentStore = consent, ready: () -> Boolean) {
    worker = AiAssistTranscriptionHost(jobs, cloud, temps, events) { now }.deferUntil { ready() }
    host = scope.p7Host(worker, store, results)
    client = scope.p7Client(host)
  }

  /** Un registro dei consensi senza le revisioni della trascrizione, come quello di una PampAI di prima. */
  private fun plainStore(base: AiAssistConsentStore = InMemoryAiAssistConsentStore()) = object : AiAssistConsentStore by base {}

  @Test fun laConfermaDelPrezzoDiceSeValeESiRipete() = runTest {
    for (approved in listOf(true, false)) scenario {
      services = listOf(paid.copy(microsPerMinute = null))
      start()
      steps()
      assertEquals("price_confirm", state().reason)
      val decision = state().decisionId
      var ready = false
      deferred { ready }
      assertEquals(notReady, worker.confirmPrice(NotesP7, First, approved, decision))
      ready = true
      assertEquals("la scelta non e' applicata di nascosto", "price_confirm", state().reason)
      assertEquals(0, calls.size)
      assertEquals(stale, worker.confirmPrice(NotesP7, First, approved, "synthetic0000009"))
      assertEquals(stale, worker.confirmPrice(NotesP7, First, approved))
      assertEquals(applied, worker.confirmPrice(NotesP7, First, approved, decision))
      assertEquals("gia' risposto", stale, worker.confirmPrice(NotesP7, First, approved, decision))
      worker.runWorker()
      assertEquals(if (approved) "done" else "cancelled", state().state)
      assertEquals(if (approved) 2 else 0, calls.size)
    }
  }

  @Test fun laFatturazioneELeScelteDiconoSeValgono() = runTest {
    scenario {
      start()
      var ready = false
      deferred { ready }
      assertEquals(notReady, worker.billingChanged(NotesP7, First))
      assertEquals(notReady, worker.choose(NotesP7, First, "retry", "synthetic0000009"))
      ready = true
      assertEquals("non e' in attesa", stale, worker.billingChanged(NotesP7, First))
      assertEquals(stale, worker.choose(NotesP7, First, "retry", "synthetic0000009"))
    }
    scenario {
      start(request.copy(ui = AiAssistTranscribeUi("pampai", true)))
      steps()
      pending(sent = true)
      restart()
      assertEquals("uncertain_spend", state().reason)
      assertEquals("decisione superata", stale, worker.choose(NotesP7, First, "retry", "synthetic0000009"))
      assertEquals(applied, worker.choose(NotesP7, First, "skip", state().decisionId))
    }
  }

  @Test fun ilPrimoConsentiDiceSeESalvatoEIlFoglioPuoRipetere() = runTest {
    scenario {
      val store = plainStore()
      var ready = false
      deferred(store) { ready }
      val consent = AiAssistConsent(host)
      val ask = consent.begin(NotesP7, setOf("transcribe")) as AiAssistConsent.Step.Ask
      val allow = ask.choices.first()
      assertEquals(notReady, host.setAppConsent(NotesP7, AiAssistConsentState.Allowed))
      assertEquals(notReady, host.setBlocked(NotesP7, false))
      val lost = consent.answer(ask, allow)
      assertEquals(AiAssistConsentState.NotAsked, lost.app)
      assertTrue("il foglio lo sa: ${lost.notSaved}", AiAssistError.NeedsApp in lost.notSaved)
      ready = true
      val saved = consent.answer(ask, allow)
      assertEquals(AiAssistConsentState.Allowed, saved.app)
      assertEquals(AiAssistConsentState.Allowed, store.appConsent(NotesP7))
      assertEquals(emptySet<String>(), saved.notSaved.filterTo(HashSet()) { store.supportsNeed(it) })
      assertEquals(applied, host.setAppConsent(NotesP7, AiAssistConsentState.Allowed))
    }
  }

  @Test fun ilNoNonAspettaLArchivio() = runTest {
    scenario {
      val ask = run {
        deferred(InMemoryAiAssistConsentStore()) { false }
        AiAssistConsent(host).begin(NotesP7, setOf("transcribe")) as AiAssistConsent.Step.Ask
      }
      val decided = AiAssistConsent(host).answer(ask, ask.choices.last())
      assertEquals(AiAssistConsentState.Denied, decided.app)
      assertEquals(emptySet<String>(), decided.notSaved)
      assertEquals(applied, host.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Denied))
    }
  }

  @Test fun unRegistroCheNonTieneIlBisognoLoDice() = runTest {
    scenario {
      val legacy = object : AiAssistConsentStore by InMemoryAiAssistConsentStore() {
        override fun supportsNeed(need: String) = need != "transcribe"
      }
      deferred(legacy) { true }
      assertEquals(AiAssistChoiceOutcome.Unsupported, host.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Allowed))
    }
  }

  /** N2 · La risposta e' arrivata, ma l'alternativa non e' piu' quella mostrata: il lavoro aspetta un'altra risposta. */
  @Test fun unAlternativaCambiataNonEUnaSceltaFatta() = runTest {
    for (choice in listOf("continue_without_words", "other_service")) scenario {
      services = listOf(paid, free)
      start(request.copy(ui = AiAssistTranscribeUi("pampai", true)))
      answer = { throw AiAssistCloudFailure.refused(429, now + 900_000) }
      steps(2)
      assertEquals("words_quota", state().reason)
      val decision = state().decisionId
      services = listOf(paid, free.copy(keyRevision = 2))
      assertEquals(choice, stale, worker.choose(NotesP7, First, choice, decision))
      assertEquals("la domanda nuova e' li'", "words_quota", state().reason)
      val again = state().decisionId
      assertTrue(again != null && again != decision)
      assertEquals("la stessa risposta alla domanda nuova vale", applied, worker.choose(NotesP7, First, choice, again))
      assertTrue(state().reason != "words_quota")
    }
  }

  /** N2 · «Aspetta» lascia il lavoro in pausa, ed e' proprio la scelta fatta. */
  @Test fun aspettareRestaUnaSceltaFatta() = runTest {
    scenario {
      services = listOf(paid, free)
      start(request.copy(ui = AiAssistTranscribeUi("pampai", true)))
      answer = { throw AiAssistCloudFailure.refused(429, now + 900_000) }
      steps(2)
      assertEquals(applied, worker.choose(NotesP7, First, "wait", state().decisionId))
      assertEquals("paused", state().state)
      assertEquals("waiting_quota", state().reason)
    }
  }

  /** N5 · Due fogli insieme: il sì del primo resta (P-31c), ma chi ha detto no sul secondo lo viene a sapere. */
  @Test fun unNoCheNonValeNonSiPerdeInSilenzio() = runTest {
    scenario {
      val store = InMemoryAiAssistConsentStore()
      host = scope.p7Host(null, store, results)
      val consent = AiAssistConsent(host)
      val a = consent.begin(NotesP7, setOf("transcribe")) as AiAssistConsent.Step.Ask
      val b = consent.begin(NotesP7, setOf("transcribe")) as AiAssistConsent.Step.Ask
      assertEquals(emptySet<String>(), consent.answer(a, a.choices.first()).notSaved)
      val no = consent.answer(b, b.choices.last())
      assertEquals("il sì di prima resta", AiAssistConsentState.Allowed, no.app)
      assertEquals(setOf(AiAssistError.NeedsApp, "transcribe"), no.notSaved)
    }
  }

  /** N5 · Un interruttore lasciato spento e' un no anche lui; un no scritto, o gia' scritto, non e' perso. */
  @Test fun ilNoAUnBisognoSoloSiSaSeNonVale() = runTest {
    scenario {
      val store = InMemoryAiAssistConsentStore()
      host = scope.p7Host(null, store, results)
      store.setAppConsent(NotesP7, AiAssistConsentState.Allowed)
      val consent = AiAssistConsent(host)
      val ask = consent.begin(NotesP7, setOf("transcribe")) as AiAssistConsent.Step.Ask
      store.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Allowed)
      assertEquals(setOf("transcribe"), consent.answer(ask, emptySet()).notSaved)
      store.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.NotAsked)
      val written = consent.answer(ask, emptySet())
      assertEquals(AiAssistConsentState.Denied, written.state("transcribe"))
      assertEquals(emptySet<String>(), written.notSaved)
      assertEquals("due no sono lo stesso no", emptySet<String>(), consent.answer(ask, emptySet()).notSaved)
    }
  }

  /** C5 · L'app bloccata altrove: niente di questo foglio vale, e riprovare non serve. Lo dice `app`, non un'attesa. */
  @Test fun conLAppBloccataAltroveIlFoglioHaUnaFine() = runTest {
    for (yes in listOf(true, false)) scenario {
      val store = InMemoryAiAssistConsentStore()
      host = scope.p7Host(null, store, results)
      store.setAppConsent(NotesP7, AiAssistConsentState.Allowed)
      val consent = AiAssistConsent(host)
      val ask = consent.begin(NotesP7, setOf("transcribe")) as AiAssistConsent.Step.Ask
      host.setAppConsent(NotesP7, AiAssistConsentState.Denied)
      val decided = consent.answer(ask, if (yes) setOf("transcribe") else emptySet())
      assertEquals(AiAssistConsentState.Denied, decided.app)
      assertEquals("un sì non vale, un no c'e' gia'", if (yes) setOf(AiAssistError.NeedsApp) else emptySet(), decided.notSaved)
      assertTrue("niente da riprovare", decided.notSaved.none { decided.state(it) == AiAssistConsentState.NotAsked })
    }
    scenario {
      host = scope.p7Host(null, InMemoryAiAssistConsentStore(), results)
      val consent = AiAssistConsent(host)
      val a = consent.begin(NotesP7, setOf("transcribe")) as AiAssistConsent.Step.Ask
      val b = consent.begin(NotesP7, setOf("transcribe")) as AiAssistConsent.Step.Ask
      assertEquals(emptySet<String>(), consent.answer(a, a.choices.last()).notSaved)
      assertEquals(setOf(AiAssistError.NeedsApp), consent.answer(b, b.choices.first()).notSaved)
    }
  }
}

@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ai.bridge.assist

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R40 · P-116 · Una revoca (`setAppConsent(Denied)`) o «Dimentica l'app» (`forget`) arrivata fra la lettura di
 * `appAllowed` e la scrittura di un consenso secondario (bisogni, pagina, file) non deve lasciare consensi orfani,
 * ne' cancellare un sì dato altrove dopo `forget`.
 */
class R40P116ConsentRaceTest {

  private val pkg = "dev.prova.tutto"
  private val policy = AiAssistPolicy(
    mapOf(
      pkg to AiAssistPolicy.Entry(
        pkg,
        "Tutto",
        AiAssistPolicy.AllScopes + AiAssistPolicy.ScopeFile + AiAssistPolicy.ScopeImageEdit +
          AiAssistPolicy.ScopeImages + AiAssistPolicy.ScopeWeb + AiAssistPolicy.ScopeTranscribe +
          AiAssistPolicy.ScopeCorrect,
      ),
    ),
  )

  /** Deposito controllato per iniettare `setAppConsent(Denied)` o `forget` esattamente fra lettura e scrittura. */
  private class HookedStore(
    val base: InMemoryAiAssistConsentStore = InMemoryAiAssistConsentStore(),
    var onSupportsNeed: ((String) -> Unit)? = null,
    var onPageConsent: (() -> Unit)? = null,
    var onFileConsent: (() -> Unit)? = null,
    var onAppConsent: (() -> Unit)? = null,
    var onNeedConsent: ((String) -> Unit)? = null,
  ) : AiAssistConsentStore by base {
    override fun appConsent(packageName: String): AiAssistConsentState {
      val value = base.appConsent(packageName)
      onAppConsent?.invoke()
      return value
    }

    override fun pageConsent(packageName: String): AiAssistConsentState {
      val value = base.pageConsent(packageName)
      onPageConsent?.invoke()
      return value
    }

    override fun fileConsent(packageName: String): AiAssistConsentState {
      val value = base.fileConsent(packageName)
      onFileConsent?.invoke()
      return value
    }

    override fun supportsNeed(need: String): Boolean {
      onSupportsNeed?.invoke(need)
      return base.supportsNeed(need)
    }

    override fun needConsent(packageName: String, need: String): AiAssistConsentState = when (need) {
      AiAssistError.NeedsApp -> appConsent(packageName)
      AiAssistError.NeedsPage -> pageConsent(packageName)
      AiAssistError.NeedsFile -> fileConsent(packageName)
      else -> {
        val value = base.needConsent(packageName, need)
        onNeedConsent?.invoke(need)
        value
      }
    }
  }

  private fun TestScope.newHost(store: AiAssistConsentStore): AiAssistHost =
    AiAssistHost(ScriptedExecutor { _, _ -> }, store, policy, scope = this, io = StandardTestDispatcher(testScheduler))

  @Test fun `revoca e forget dentro supportsNeed non lasciano consensi secondari orfani sui bisogni`() = runTest {
    for (need in listOf(AiAssistError.NeedsTranscribe, AiAssistError.NeedsImageEdit, AiAssistError.NeedsGallery)) {
      for (action in listOf("deny", "forget")) {
        for (yes in listOf(true, false)) {
          val store = HookedStore()
          val host = newHost(store)
          host.setAppConsent(pkg, AiAssistConsentState.Allowed)
          val flow = AiAssistConsent(host)
          val ask = flow.begin(pkg, setOf(need)) as AiAssistConsent.Step.Ask

          var fired = false
          store.onSupportsNeed = { n ->
            if (!fired && n == need) {
              fired = true
              if (action == "deny") host.setAppConsent(pkg, AiAssistConsentState.Denied)
              else host.forget(pkg)
            }
          }

          val decided = flow.answer(ask, if (yes) setOf(need) else emptySet())
          assertTrue("$need/$action/$yes: gancio non scattato", fired)
          assertEquals(
            "$need/$action/$yes: consenso orfano scritto sul deposito",
            AiAssistConsentState.NotAsked,
            store.base.needConsent(pkg, need),
          )
          if (action == "deny") {
            assertEquals(AiAssistConsentState.Denied, decided.app)
            assertEquals(if (yes) setOf(AiAssistError.NeedsApp) else emptySet(), decided.notSaved)
          } else {
            assertEquals(AiAssistConsentState.NotAsked, decided.app)
            assertFalse("app dimenticata non deve restare in known", pkg in store.base.known())
            assertTrue("risposta non salvata segnalata", need in decided.notSaved)
          }

          // Riautorizzando l'app il bisogno deve risultare ancora da chiedere.
          store.onSupportsNeed = null
          assertEquals(AiAssistChoiceOutcome.Applied, host.setAppConsent(pkg, AiAssistConsentState.Allowed))
          assertEquals(
            "$need/$action/$yes: dopo riautorizzazione il bisogno deve restare NotAsked",
            AiAssistConsentState.NotAsked,
            host.needConsent(pkg, need),
          )
        }
      }
    }
  }

  @Test fun `revoca e forget fra appAllowed e setPageConsent non lasciano pagina orfana`() = runTest {
    for (action in listOf("deny", "forget")) {
      for (yes in listOf(true, false)) {
        val store = HookedStore()
        val host = newHost(store)
        host.setAppConsent(pkg, AiAssistConsentState.Allowed)
        val flow = AiAssistConsent(host)
        val ask = flow.begin(pkg, withPage = true) as AiAssistConsent.Step.Ask

        var fired = false
        store.onPageConsent = {
          if (!fired) {
            fired = true
            if (action == "deny") host.setAppConsent(pkg, AiAssistConsentState.Denied)
            else host.forget(pkg)
          }
        }

        val decided = flow.answer(ask, if (yes) setOf(AiAssistError.NeedsPage) else emptySet())
        assertTrue("$action/$yes: gancio non scattato", fired)
        assertEquals("$action/$yes: pagina orfana salvata", AiAssistConsentState.NotAsked, store.base.pageConsent(pkg))
        if (action == "forget") {
          assertEquals(AiAssistConsentState.NotAsked, decided.app)
          assertFalse(pkg in store.base.known())
          assertTrue(AiAssistError.NeedsPage in decided.notSaved)
        } else {
          assertEquals(AiAssistConsentState.Denied, decided.app)
        }

        store.onPageConsent = null
        assertEquals(AiAssistChoiceOutcome.Applied, host.setAppConsent(pkg, AiAssistConsentState.Allowed))
        assertEquals(AiAssistConsentState.NotAsked, host.consents.pageConsent(pkg))
      }
    }
  }

  @Test fun `revoca e forget fra appAllowed e setFileConsent non lasciano file orfano`() = runTest {
    for (action in listOf("deny", "forget")) {
      for (yes in listOf(true, false)) {
        val store = HookedStore()
        val host = newHost(store)
        host.setAppConsent(pkg, AiAssistConsentState.Allowed)
        val flow = AiAssistConsent(host)
        val ask = flow.begin(pkg, withFile = true) as AiAssistConsent.Step.Ask

        var fired = false
        store.onFileConsent = {
          if (!fired) {
            fired = true
            if (action == "deny") host.setAppConsent(pkg, AiAssistConsentState.Denied)
            else host.forget(pkg)
          }
        }

        val decided = flow.answer(ask, if (yes) setOf(AiAssistError.NeedsFile) else emptySet())
        assertTrue("$action/$yes: gancio non scattato", fired)
        assertEquals("$action/$yes: file orfano salvato", AiAssistConsentState.NotAsked, store.base.fileConsent(pkg))
        if (action == "forget") {
          assertEquals(AiAssistConsentState.NotAsked, decided.app)
          assertFalse(pkg in store.base.known())
          assertTrue(AiAssistError.NeedsFile in decided.notSaved)
        } else {
          assertEquals(AiAssistConsentState.Denied, decided.app)
        }

        store.onFileConsent = null
        assertEquals(AiAssistChoiceOutcome.Applied, host.setAppConsent(pkg, AiAssistConsentState.Allowed))
        assertEquals(AiAssistConsentState.NotAsked, host.consents.fileConsent(pkg))
      }
    }
  }

  @Test fun `revoca durante lettura di appAllowed sul foglio iniziale con app e bisogno non lascia orfani`() = runTest {
    for (action in listOf("deny", "forget")) {
      val store = HookedStore()
      val host = newHost(store)
      val flow = AiAssistConsent(host)
      val ask = flow.begin(pkg, setOf(AiAssistError.NeedsTranscribe)) as AiAssistConsent.Step.Ask
      assertTrue(ask.askApp)

      var fired = false
      store.onSupportsNeed = { n ->
        if (!fired && n == AiAssistError.NeedsTranscribe) {
          fired = true
          if (action == "deny") host.setAppConsent(pkg, AiAssistConsentState.Denied)
          else host.forget(pkg)
        }
      }

      val decided = flow.answer(ask, ask.choices.first())
      assertTrue("$action: gancio non scattato", fired)
      assertEquals(
        "$action: transcribe orfano scritto dopo la revoca",
        AiAssistConsentState.NotAsked,
        store.base.needConsent(pkg, AiAssistError.NeedsTranscribe),
      )
      assertEquals(
        if (action == "deny") AiAssistConsentState.Denied else AiAssistConsentState.NotAsked,
        decided.app,
      )

      store.onSupportsNeed = null
      assertEquals(AiAssistChoiceOutcome.Applied, host.setAppConsent(pkg, AiAssistConsentState.Allowed))
      assertEquals(AiAssistConsentState.NotAsked, host.needConsent(pkg, AiAssistError.NeedsTranscribe))
    }
  }

  @Test fun `revoca fra stillOpen e setAppConsent sul foglio iniziale non sovrascrive Denied`() = runTest {
    val store = HookedStore()
    val host = newHost(store)
    val flow = AiAssistConsent(host)
    val ask = flow.begin(pkg, setOf(AiAssistError.NeedsTranscribe)) as AiAssistConsent.Step.Ask

    var fired = false
    store.onAppConsent = {
      if (!fired) {
        fired = true
        host.setAppConsent(pkg, AiAssistConsentState.Denied)
      }
    }

    val decided = flow.answer(ask, ask.choices.first())
    assertTrue(fired)
    assertEquals(AiAssistConsentState.Denied, store.base.appConsent(pkg))
    assertEquals(AiAssistConsentState.NotAsked, store.base.needConsent(pkg, AiAssistError.NeedsTranscribe))
    assertEquals(AiAssistConsentState.Denied, decided.app)
    assertEquals(setOf(AiAssistError.NeedsApp), decided.notSaved)
  }

  /**
   * `forgetAlsoDropsYesGivenElsewhere`:
   * 1) se un altro foglio ha già dato un sì (`app` o `page`) e poi `forget` arriva durante `answer`, nessun orfano
   *    viene scritto dal foglio corrente;
   * 2) se dopo `forget` un altro foglio riautorizza subito l'app e un altro bisogno (`page`) prima che `answer` termini,
   *    il nuovo sì dato altrove resta intatto (nessun `forget` di pulizia postuma) mentre il bisogno del foglio vecchio
   *    resta `NotAsked` per timbro `Stale`.
   */
  @Test fun forgetAlsoDropsYesGivenElsewhere() = runTest {
    // Parte 1: app + page già consentiti altrove, forget arriva durante answer(transcribe) -> tutto NotAsked, zero orfani.
    run {
      val store = HookedStore()
      val host = newHost(store)
      host.setAppConsent(pkg, AiAssistConsentState.Allowed)
      host.setPageConsent(pkg, AiAssistConsentState.Allowed)
      val flow = AiAssistConsent(host)
      val ask = flow.begin(pkg, setOf(AiAssistError.NeedsTranscribe)) as AiAssistConsent.Step.Ask

      var fired = false
      store.onSupportsNeed = { n ->
        if (!fired && n == AiAssistError.NeedsTranscribe) {
          fired = true
          host.forget(pkg)
        }
      }

      val decided = flow.answer(ask, setOf(AiAssistError.NeedsTranscribe))
      assertTrue(fired)
      assertEquals(AiAssistConsentState.NotAsked, decided.app)
      assertEquals(AiAssistConsentState.NotAsked, store.base.appConsent(pkg))
      assertEquals(AiAssistConsentState.NotAsked, store.base.pageConsent(pkg))
      assertEquals(AiAssistConsentState.NotAsked, store.base.needConsent(pkg, AiAssistError.NeedsTranscribe))
      assertFalse(pkg in store.base.known())
    }

    // Parte 2: forget arriva durante answer(transcribe), poi altrove arrivano subito app=Allowed e page=Allowed.
    // Il foglio vecchio non scrive transcribe (timbro Stale) e non chiama forget, quindi il sì dato altrove resta!
    run {
      val store = HookedStore()
      val host = newHost(store)
      host.setAppConsent(pkg, AiAssistConsentState.Allowed)
      val flow = AiAssistConsent(host)
      val ask = flow.begin(pkg, setOf(AiAssistError.NeedsTranscribe)) as AiAssistConsent.Step.Ask

      var fired = false
      store.onSupportsNeed = { n ->
        if (!fired && n == AiAssistError.NeedsTranscribe) {
          fired = true
          host.forget(pkg)
          host.setAppConsent(pkg, AiAssistConsentState.Allowed)
          host.setPageConsent(pkg, AiAssistConsentState.Allowed)
        }
      }

      val decided = flow.answer(ask, setOf(AiAssistError.NeedsTranscribe))
      assertTrue(fired)
      assertEquals("il sì all'app dato altrove dopo forget resta", AiAssistConsentState.Allowed, store.base.appConsent(pkg))
      assertEquals("il sì alla pagina dato altrove dopo forget resta", AiAssistConsentState.Allowed, store.base.pageConsent(pkg))
      assertEquals("il bisogno del foglio vecchio non si scrive dopo forget", AiAssistConsentState.NotAsked, store.base.needConsent(pkg, AiAssistError.NeedsTranscribe))
      assertEquals(AiAssistConsentState.Allowed, decided.app)
      assertEquals(AiAssistConsentState.NotAsked, decided.state(AiAssistError.NeedsTranscribe))
      assertEquals(setOf(AiAssistError.NeedsTranscribe), decided.notSaved)
    }
  }

  @Test fun `negare images gallery e web su foglio secondario li salva tutti Denied con notSaved vuoto`() = runTest {
    val store = HookedStore()
    val host = newHost(store)
    host.setAppConsent(pkg, AiAssistConsentState.Allowed)
    val flow = AiAssistConsent(host)
    val ask = flow.begin(
      pkg,
      setOf(AiAssistError.NeedsImages, AiAssistError.NeedsGallery, AiAssistError.NeedsWeb),
    ) as AiAssistConsent.Step.Ask
    assertFalse(ask.askApp)

    val decided = flow.answer(ask, emptySet())
    assertEquals(AiAssistConsentState.Denied, decided.state(AiAssistError.NeedsImages))
    assertEquals(AiAssistConsentState.Denied, decided.state(AiAssistError.NeedsGallery))
    assertEquals(AiAssistConsentState.Denied, decided.state(AiAssistError.NeedsWeb))
    assertEquals(emptySet<String>(), decided.notSaved)
    assertEquals(AiAssistConsentState.Denied, store.base.needConsent(pkg, AiAssistError.NeedsImages))
    assertEquals(AiAssistConsentState.Denied, store.base.needConsent(pkg, AiAssistError.NeedsGallery))
    assertEquals(AiAssistConsentState.Denied, store.base.needConsent(pkg, AiAssistError.NeedsWeb))
  }

  @Test fun `Allowed concorrente fra stillOpen e scrittura Denied non viene sovrascritto su app page file e need`() = runTest {
    // 1. app (foglio iniziale con app + bisogno): Allowed concorrente vince e il bisogno resta NotAsked.
    run {
      val store = HookedStore()
      val host = newHost(store)
      val flow = AiAssistConsent(host)
      val ask = flow.begin(pkg, setOf(AiAssistError.NeedsTranscribe)) as AiAssistConsent.Step.Ask
      var fired = false
      store.onAppConsent = {
        if (!fired) {
          fired = true
          host.setAppConsent(pkg, AiAssistConsentState.Allowed)
        }
      }
      val decided = flow.answer(ask, emptySet())
      assertTrue(fired)
      assertEquals("Allowed concorrente su app non deve essere sovrascritto", AiAssistConsentState.Allowed, store.base.appConsent(pkg))
      assertEquals(AiAssistConsentState.Allowed, decided.app)
      assertEquals("il no sul foglio iniziale non deve negare il bisogno", AiAssistConsentState.NotAsked, store.base.needConsent(pkg, AiAssistError.NeedsTranscribe))
      assertTrue(AiAssistError.NeedsApp in decided.notSaved)
    }

    // 2. page (foglio secondario).
    run {
      val store = HookedStore()
      val host = newHost(store)
      host.setAppConsent(pkg, AiAssistConsentState.Allowed)
      val flow = AiAssistConsent(host)
      val ask = flow.begin(pkg, withPage = true) as AiAssistConsent.Step.Ask
      var fired = false
      store.onPageConsent = {
        if (!fired) {
          fired = true
          host.setPageConsent(pkg, AiAssistConsentState.Allowed)
        }
      }
      val decided = flow.answer(ask, emptySet())
      assertTrue(fired)
      assertEquals("Allowed concorrente su page non deve essere sovrascritto", AiAssistConsentState.Allowed, store.base.pageConsent(pkg))
      assertEquals(AiAssistConsentState.Allowed, decided.page)
      assertEquals(setOf(AiAssistError.NeedsPage), decided.notSaved)
    }

    // 3. file (foglio secondario).
    run {
      val store = HookedStore()
      val host = newHost(store)
      host.setAppConsent(pkg, AiAssistConsentState.Allowed)
      val flow = AiAssistConsent(host)
      val ask = flow.begin(pkg, withFile = true) as AiAssistConsent.Step.Ask
      var fired = false
      store.onFileConsent = {
        if (!fired) {
          fired = true
          host.setFileConsent(pkg, AiAssistConsentState.Allowed)
        }
      }
      val decided = flow.answer(ask, emptySet())
      assertTrue(fired)
      assertEquals("Allowed concorrente su file non deve essere sovrascritto", AiAssistConsentState.Allowed, store.base.fileConsent(pkg))
      assertEquals(AiAssistConsentState.Allowed, decided.file)
      assertEquals(setOf(AiAssistError.NeedsFile), decided.notSaved)
    }

    // 4. need estesi (foglio secondario).
    for (need in listOf(AiAssistError.NeedsTranscribe, AiAssistError.NeedsImageEdit)) {
      val store = HookedStore()
      val host = newHost(store)
      host.setAppConsent(pkg, AiAssistConsentState.Allowed)
      val flow = AiAssistConsent(host)
      val ask = flow.begin(pkg, setOf(need)) as AiAssistConsent.Step.Ask
      var fired = false
      store.onNeedConsent = { n ->
        if (!fired && n == need) {
          fired = true
          host.setNeedConsent(pkg, need, AiAssistConsentState.Allowed)
        }
      }
      val decided = flow.answer(ask, emptySet())
      assertTrue("$need: gancio non scattato", fired)
      assertEquals("$need: Allowed concorrente non deve essere sovrascritto", AiAssistConsentState.Allowed, store.base.needConsent(pkg, need))
      assertEquals(AiAssistConsentState.Allowed, decided.state(need))
      assertEquals(setOf(need), decided.notSaved)
    }
  }
}

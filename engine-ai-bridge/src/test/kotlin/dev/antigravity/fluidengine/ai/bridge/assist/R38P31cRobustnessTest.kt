package dev.antigravity.fluidengine.ai.bridge.assist

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · P-31c, seguito della revisione di `04fa7f85` · **Il consenso regge un registro di prima e un foglio vecchio.** Un
 * `AiAssistConsentStore` scritto prima della R38 (solo app, pagina e file) in un PampAI che concede un ambito nuovo: per un
 * bisogno che non sa tenere risponde «non concesso» (fail-closed), il foglio non lo chiede (niente foglio riaperto
 * all'infinito), la risposta non scrive a meta' e la revoca da «App che usano PampAI» non lancia (sonda S9). E un foglio
 * rimasto aperto non blocca l'app che nel frattempo ha detto sì.
 */
class R38P31cRobustnessTest {
  private val pkg = "dev.prova.galleria"
  private val policy = AiAssistPolicy(mapOf(pkg to AiAssistPolicy.Entry(pkg, "Galleria", AiAssistPolicy.AllScopes + AiAssistPolicy.ScopeImageEdit + AiAssistPolicy.ScopeFile)))

  /** Un registro di PampAI scritto per la R37: tiene solo app e pagina (il file col suo metodo di serie). */
  private class R37Store : AiAssistConsentStore {
    val map = HashMap<String, AiAssistConsentState>()
    override fun appConsent(packageName: String) = map["a$packageName"] ?: AiAssistConsentState.NotAsked
    override fun setAppConsent(packageName: String, consent: AiAssistConsentState) { map["a$packageName"] = consent }
    override fun pageConsent(packageName: String) = map["p$packageName"] ?: AiAssistConsentState.NotAsked
    override fun setPageConsent(packageName: String, consent: AiAssistConsentState) { map["p$packageName"] = consent }
    override fun forget(packageName: String) { map.keys.removeAll { it.endsWith(packageName) } }
    override fun known(): Set<String> = map.keys.map { it.drop(1) }.toSet()
  }

  private fun TestScope.host(store: AiAssistConsentStore) =
    AiAssistHost(ScriptedExecutor { _, _ -> }, store, policy, scope = this, io = StandardTestDispatcher(testScheduler))

  @Test fun `un registro della R37 risponde non concesso per i bisogni nuovi e non lancia mai`() = runTest {
    val old = R37Store()
    assertEquals(AiAssistConsentState.Denied, old.needConsent(pkg, AiAssistError.NeedsImageEdit))
    assertEquals(AiAssistConsentState.Denied, old.needConsent(pkg, "inventato"))
    // Scrivere un bisogno che non sa tenere non fa niente (e non lancia): resta «non concesso».
    old.setNeedConsent(pkg, AiAssistError.NeedsImageEdit, AiAssistConsentState.Allowed)
    assertEquals(AiAssistConsentState.Denied, old.needConsent(pkg, AiAssistError.NeedsImageEdit))
    // I tre di sempre passano dai loro metodi.
    old.setNeedConsent(pkg, AiAssistError.NeedsApp, AiAssistConsentState.Allowed)
    assertEquals(AiAssistConsentState.Allowed, old.appConsent(pkg))
  }

  @Test fun `con un registro della R37 il foglio non chiede quello che non sa tenere, e niente si scrive a meta'`() = runTest {
    val old = R37Store()
    val host = host(old)
    val flow = AiAssistConsent(host)
    val step = flow.begin(pkg, setOf(AiAssistError.NeedsImageEdit))
    // La prima volta si chiede solo l'app: la modifica delle foto non si puo' tenere, quindi non si chiede.
    val ask = step as AiAssistConsent.Step.Ask
    assertTrue(ask.askApp)
    assertTrue(ask.needs.isEmpty())
    val decided = flow.answer(ask, ask.choices.first())
    assertEquals(AiAssistConsentState.Allowed, decided.app)
    assertEquals(AiAssistConsentState.Denied, decided.state(AiAssistError.NeedsImageEdit))
    // Il foglio dopo non si riapre all'infinito: e' deciso.
    assertTrue(flow.begin(pkg, setOf(AiAssistError.NeedsImageEdit)) is AiAssistConsent.Step.Decided)
    // L'ospite decide dal registro: manca il sì (non concesso), e lo dice.
    val refusal = host.consentRefusal(pkg, setOf(AiAssistError.NeedsImageEdit))!!
    assertEquals(AiAssistError.ConsentRequired, refusal.code)
    assertEquals(setOf(AiAssistError.NeedsImageEdit), refusal.needs)
    // «App che usano PampAI»: la revoca non lancia, e le righe sono solo quelle che il registro sa tenere.
    host.setNeedConsent(pkg, AiAssistError.NeedsImageEdit, AiAssistConsentState.Denied)
    assertFalse(AiAssistError.NeedsImageEdit in host.consentsOf(pkg))
  }

  @Test fun `un foglio rimasto aperto non blocca l'app che intanto ha detto sì`() = runTest {
    val consents = InMemoryAiAssistConsentStore()
    val host = host(consents)
    val flow = AiAssistConsent(host)
    // Due fogli aperti insieme (due tocchi): nel primo l'utente consente, poi chiude il secondo con «Non consentire».
    val first = flow.begin(pkg, setOf(AiAssistError.NeedsImageEdit)) as AiAssistConsent.Step.Ask
    val stale = flow.begin(pkg, setOf(AiAssistError.NeedsImageEdit)) as AiAssistConsent.Step.Ask
    flow.answer(first, first.choices.first())
    val after = flow.answer(stale, stale.choices.last())
    assertEquals(AiAssistConsentState.Allowed, after.app)
    assertEquals(AiAssistConsentState.Allowed, consents.appConsent(pkg))
    assertEquals(AiAssistConsentState.Allowed, consents.needConsent(pkg, AiAssistError.NeedsImageEdit))
    // E un no detto davvero (dalle impostazioni) non lo cambia un foglio vecchio che consentiva.
    val stale2 = AiAssistConsent.Step.Ask(pkg, "Galleria", askApp = false, askPage = false, needs = setOf(AiAssistError.NeedsImageEdit))
    host.setNeedConsent(pkg, AiAssistError.NeedsImageEdit, AiAssistConsentState.Denied)
    flow.answer(stale2, stale2.choices.first())
    assertEquals(AiAssistConsentState.Denied, consents.needConsent(pkg, AiAssistError.NeedsImageEdit))
  }
}

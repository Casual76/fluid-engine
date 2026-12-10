package dev.antigravity.fluidengine.ai.bridge.assist

import android.app.Activity
import android.content.Intent
import org.robolectric.RuntimeEnvironment
import dev.antigravity.fluidengine.foundation.FluidLanguage
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R38 · P-31c · Il consenso generalizzato: `consentIntent(needs)`, le risposte nuove (`image_edit`, `images`, `web`,
 * `gallery`, `transcribe`, `correct`) con **una sola** implementazione (la richiesta, il foglio, la risposta, il registro,
 * gli extra, «App che usano PampAI»), e la forma di prima (`consentIntent(page, file)`) che resta identica.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class R38P31cConsentNeedsTest {

  private val all = "dev.prova.tutto"
  private val little = "dev.prova.poco"
  private val keyboard = "dev.prova.tastiera"
  private val newNeeds = listOf(
    AiAssistError.NeedsImageEdit, AiAssistError.NeedsImages, AiAssistError.NeedsWeb,
    AiAssistError.NeedsGallery, AiAssistError.NeedsTranscribe, AiAssistError.NeedsCorrect,
  )

  private val policy = AiAssistPolicy(
    mapOf(
      all to AiAssistPolicy.Entry(
        all, "Tutto",
        AiAssistPolicy.AllScopes + AiAssistPolicy.ScopeFile + AiAssistPolicy.ScopeImageEdit + AiAssistPolicy.ScopeImages +
          AiAssistPolicy.ScopeWeb + AiAssistPolicy.ScopeTranscribe + AiAssistPolicy.ScopeCorrect,
      ),
      little to AiAssistPolicy.Entry(little, "Poco", setOf(AiAssistPolicy.ScopeAnswer, AiAssistPolicy.ScopePage)),
      keyboard to AiAssistPolicy.Entry(
        keyboard, "Tastiera",
        setOf(AiAssistPolicy.ScopeAnswer, AiAssistPolicy.ScopeImages, AiAssistPolicy.ScopeWeb, AiAssistPolicy.ScopeImageEdit),
        requiresHistory = true,
      ),
    ),
  )

  private fun TestScope.host(consents: AiAssistConsentStore = InMemoryAiAssistConsentStore()): AiAssistHost =
    AiAssistHost(ScriptedExecutor { _, _ -> }, consents, policy, scope = this, io = StandardTestDispatcher(testScheduler))

  private fun allowApp(consents: InMemoryAiAssistConsentStore, vararg pkgs: String) = consents.apply { pkgs.forEach { setAppConsent(it, AiAssistConsentState.Allowed) } }

  @Test fun `le sei risposte nuove passano dalla stessa strada - richiesta, foglio, risposta, registro`() = runTest {
    for (need in newNeeds) {
      val consents = allowApp(InMemoryAiAssistConsentStore(), all)
      val host = host(consents)
      val flow = AiAssistConsent(host)
      val ask = flow.begin(all, setOf(need)) as AiAssistConsent.Step.Ask
      assertFalse(need, ask.askApp)
      assertEquals(need, setOf(need), ask.needs)
      assertTrue(need, ask.question(FluidLanguage.Italian).startsWith("Tutto "))
      assertTrue(need, ask.question(FluidLanguage.Italian).endsWith("Consenti?"))
      assertTrue(need, ask.question(FluidLanguage.English).endsWith("Allow?"))
      assertEquals(listOf("Consenti", "Non consentire"), ask.choices(FluidLanguage.Italian).map { it.label })
      val decided = flow.answer(ask, ask.choices.first())
      assertEquals(need, AiAssistConsentState.Allowed, decided.state(need))
      assertEquals(need, AiAssistConsentState.Allowed, consents.needConsent(all, need))
      assertEquals(need, AiAssistConsentState.Allowed, host.needConsent(all, need))
      // Detto sì: niente piu' da chiedere.
      assertEquals(AiAssistConsentState.Allowed, (flow.begin(all, setOf(need)) as AiAssistConsent.Step.Decided).state(need))
      // E la risposta va all'app negli extra del risultato.
      val answer = AiAssistConsent.resultOf(Activity.RESULT_OK, AiAssistConsent.resultIntent(decided))!!
      assertEquals(need, AiAssistConsentState.Allowed, answer.state(need))
      assertEquals(AiAssistConsentState.Allowed, answer.app)

      // Il no si ricorda: non si chiede piu', e si cambia da «App che usano PampAI».
      val consents2 = allowApp(InMemoryAiAssistConsentStore(), all)
      val flow2 = AiAssistConsent(host(consents2))
      val ask2 = flow2.begin(all, setOf(need)) as AiAssistConsent.Step.Ask
      val no = flow2.answer(ask2, ask2.choices.last())
      assertEquals(AiAssistConsentState.Denied, no.state(need))
      assertEquals(AiAssistConsentState.Allowed, no.app)
      assertEquals(AiAssistConsentState.Denied, (flow2.begin(all, setOf(need)) as AiAssistConsent.Step.Decided).state(need))
    }
  }

  @Test fun `la prima volta un foglio solo con l'app e i bisogni, e il no all'app non decide il resto`() = runTest {
    val consents = InMemoryAiAssistConsentStore()
    val flow = AiAssistConsent(host(consents))
    val ask = flow.begin(all, setOf(AiAssistError.NeedsImageEdit, AiAssistError.NeedsFile)) as AiAssistConsent.Step.Ask
    assertTrue(ask.askApp)
    assertTrue(ask.askFile)
    assertEquals(setOf(AiAssistError.NeedsImageEdit), ask.needs)
    val q = ask.question(FluidLanguage.Italian)
    assertTrue(q, q.startsWith("Tutto vuole usare Aria."))
    assertTrue(q, q.contains("foto"))
    // «Non consentire» la prima volta: l'app e' rifiutata, le foto restano da chiedere (non servono piu').
    val no = flow.answer(ask, ask.choices.last())
    assertEquals(AiAssistConsentState.Denied, no.app)
    assertEquals(AiAssistConsentState.NotAsked, no.state(AiAssistError.NeedsImageEdit))
    assertEquals(AiAssistConsentState.NotAsked, consents.needConsent(all, AiAssistError.NeedsImageEdit))
    // Un'app rifiutata non viene richiesta.
    assertTrue(flow.begin(all, setOf(AiAssistError.NeedsImageEdit)) is AiAssistConsent.Step.Decided)

    val consents2 = InMemoryAiAssistConsentStore()
    val flow2 = AiAssistConsent(host(consents2))
    val ask2 = flow2.begin(all, setOf(AiAssistError.NeedsImageEdit, AiAssistError.NeedsTranscribe)) as AiAssistConsent.Step.Ask
    val yes = flow2.answer(ask2, ask2.choices.first())
    assertEquals(AiAssistConsentState.Allowed, yes.app)
    assertEquals(AiAssistConsentState.Allowed, yes.state(AiAssistError.NeedsImageEdit))
    assertEquals(AiAssistConsentState.Allowed, yes.state(AiAssistError.NeedsTranscribe))
  }

  @Test fun `un'app non puo' allargare il consenso da sola`() = runTest {
    val consents = allowApp(InMemoryAiAssistConsentStore(), little, all)
    val host = host(consents)
    val flow = AiAssistConsent(host)
    // Bisogni senza il loro ambito nella tabella di PampAI, e uno inventato: non si chiedono e non si scrivono.
    val step = flow.begin(little, setOf(AiAssistError.NeedsImageEdit, AiAssistError.NeedsTranscribe, "superpoteri"))
    assertTrue(step is AiAssistConsent.Step.Decided)
    assertEquals(AiAssistConsentState.NotAsked, (step as AiAssistConsent.Step.Decided).state(AiAssistError.NeedsImageEdit))
    assertTrue(consents.known() == setOf(little, all))
    // Una risposta preparata dall'app con bisogni che il foglio non ha chiesto non scrive niente.
    val ask = flow.begin(all, setOf(AiAssistError.NeedsWeb)) as AiAssistConsent.Step.Ask
    val forged = AiAssistConsent.Choice("Consenti", allowApp = true, allowPage = true, allowFile = true, allows = setOf(AiAssistError.NeedsWeb, AiAssistError.NeedsImageEdit, AiAssistError.NeedsCorrect))
    flow.answer(ask, forged)
    assertEquals(AiAssistConsentState.Allowed, consents.needConsent(all, AiAssistError.NeedsWeb))
    assertEquals(AiAssistConsentState.NotAsked, consents.needConsent(all, AiAssistError.NeedsImageEdit))
    assertEquals(AiAssistConsentState.NotAsked, consents.needConsent(all, AiAssistError.NeedsCorrect))
    // L'ospite decide dal suo registro, mai da quello che l'app dice: manca il sì → consent_required coi bisogni.
    val refusal = host.consentRefusal(all, setOf(AiAssistError.NeedsImageEdit, AiAssistError.NeedsWeb))!!
    assertEquals(AiAssistError.ConsentRequired, refusal.code)
    assertEquals(setOf(AiAssistError.NeedsImageEdit), refusal.needs)
    assertNull(host.consentRefusal(all, setOf(AiAssistError.NeedsWeb)))
    // Un'app senza l'ambito: not_authorized, non un foglio.
    assertEquals(AiAssistError.NotAuthorized, host.consentRefusal(little, setOf(AiAssistError.NeedsImageEdit))!!.code)
    // Un'app fuori tabella non riceve un foglio.
    assertEquals(AiAssistConsent.Step.Refused, flow.begin("dev.prova.estranea", setOf(AiAssistError.NeedsWeb)))
  }

  @Test fun `la galleria della tastiera e' un interruttore dentro il foglio unico`() = runTest {
    val consents = InMemoryAiAssistConsentStore()
    val flow = AiAssistConsent(host(consents))
    val needs = setOf(AiAssistError.NeedsImages, AiAssistError.NeedsWeb, AiAssistError.NeedsImageEdit, AiAssistError.NeedsGallery)
    val ask = flow.begin(keyboard, needs) as AiAssistConsent.Step.Ask
    assertTrue(ask.askApp)
    assertTrue(ask.history)
    assertEquals(needs, ask.needs)
    assertEquals(setOf(AiAssistError.NeedsGallery), ask.optional)
    // L'utente consente e lascia spento «Cercare anche nelle tue foto».
    val decided = flow.answer(ask, ask.choices.first().allows - AiAssistError.NeedsGallery)
    assertEquals(AiAssistConsentState.Allowed, decided.app)
    assertEquals(AiAssistConsentState.Allowed, decided.state(AiAssistError.NeedsImages))
    assertEquals(AiAssistConsentState.Allowed, decided.state(AiAssistError.NeedsWeb))
    assertEquals(AiAssistConsentState.Allowed, decided.state(AiAssistError.NeedsImageEdit))
    assertEquals(AiAssistConsentState.Denied, decided.state(AiAssistError.NeedsGallery))
    // «App che usano PampAI»: le righe dell'app sono quelle dei suoi ambiti, con lo stato.
    val host = host(consents)
    assertEquals(
      mapOf(
        AiAssistError.NeedsApp to AiAssistConsentState.Allowed,
        AiAssistError.NeedsImageEdit to AiAssistConsentState.Allowed,
        AiAssistError.NeedsImages to AiAssistConsentState.Allowed,
        AiAssistError.NeedsGallery to AiAssistConsentState.Denied,
        AiAssistError.NeedsWeb to AiAssistConsentState.Allowed,
      ),
      host.consentsOf(keyboard),
    )
    // Riaccesa dalle impostazioni.
    host.setNeedConsent(keyboard, AiAssistError.NeedsGallery, AiAssistConsentState.Allowed)
    assertEquals(AiAssistConsentState.Allowed, consents.needConsent(keyboard, AiAssistError.NeedsGallery))
    // E dimenticata: tutto torna da chiedere.
    host.forget(keyboard)
    assertTrue(host.consentsOf(keyboard).values.all { it == AiAssistConsentState.NotAsked })
  }

  @Test fun `la domanda in inglese per i bisogni nuovi non ha parole italiane`() = runTest {
    val flow = AiAssistConsent(host(InMemoryAiAssistConsentStore()))
    for (need in newNeeds) {
      val ask = flow.begin(all, setOf(need)) as AiAssistConsent.Step.Ask
      val en = ask.question(FluidLanguage.English)
      assertTrue(en, en.startsWith("Tutto wants to use Aria."))
      listOf("vuole", "Consenti", "la tua chiave", "foto", "«").forEach { assertFalse("«$it» in: $en", en.contains(it)) }
      assertEquals(listOf("Allow", "Don't Allow"), ask.choices(FluidLanguage.English).map { it.label })
      val it = ask.question(FluidLanguage.Italian)
      assertFalse(it, it.contains("Allow"))
    }
  }

  // ── gli Intent: la forma di prima resta identica ─────────────────────────────────────────────────────────────

  private val info = AiAssistHostInfo("dev.pampa.pampai", "dev.pampa.pampai.ai.assist", 10_123)

  private fun TestScope.client() = AiAssistClient(AiAssistClientConfig(), { AiAssistClient.Located.Found(info) }, DirectConnector(null, Apps.school), StandardTestDispatcher(testScheduler))

  /** L'Intent come lo costruiva la R37 (`AiAssistClient.consentIntent(page, file)`, c88891c6). */
  private fun r37Intent(page: Boolean, file: Boolean): Intent =
    Intent(AiAssistConsent.ACTION).setPackage(info.packageName).putExtra(AiAssistConsent.EXTRA_WITH_PAGE, page).putExtra(AiAssistConsent.EXTRA_WITH_FILE, file)

  @Suppress("DEPRECATION")
  private fun assertSameIntent(expected: Intent, actual: Intent) {
    assertTrue(expected.filterEquals(actual))
    assertEquals(expected.extras!!.keySet(), actual.extras!!.keySet())
    expected.extras!!.keySet().forEach { assertEquals(it, expected.extras!!.get(it), actual.extras!!.get(it)) }
  }

  @Test fun `consentIntent(page, file) da' lo stesso Intent della R37, ed e' un involucro di consentIntent(needs)`() = runTest {
    val client = client()
    for (page in listOf(false, true)) for (file in listOf(false, true)) {
      assertSameIntent(r37Intent(page, file), client.consentIntent(page, file)!!)
      val needs = buildSet { if (page) add(AiAssistError.NeedsPage); if (file) add(AiAssistError.NeedsFile) }
      assertSameIntent(r37Intent(page, file), client.consentIntent(needs)!!)
    }
    assertSameIntent(r37Intent(false, false), client.consentIntent()!!)
    // Con un bisogno nuovo c'e' in piu' l'elenco, e gli extra di prima restano giusti per una PampAI di prima.
    val intent = client.consentIntent(setOf(AiAssistError.NeedsPage, AiAssistError.NeedsImageEdit, "inventato"))!!
    assertTrue(AiAssistConsent.wantsPage(intent))
    assertFalse(AiAssistConsent.wantsFile(intent))
    assertEquals(setOf(AiAssistError.NeedsPage, AiAssistError.NeedsImageEdit), AiAssistConsent.needsOf(intent))
  }

  @Test fun `una PampAI nuova legge la richiesta di un'app di prima come la R37`() = runTest {
    val states = AiAssistConsentState.entries
    for (app in states) for (page in states) for (file in states) for (withPage in listOf(false, true)) for (withFile in listOf(false, true)) {
      val consents = InMemoryAiAssistConsentStore().apply { setAppConsent(all, app); setPageConsent(all, page); setFileConsent(all, file) }
      val flow = AiAssistConsent(host(consents))
      val legacy = flow.begin(all, withPage, withFile)
      val viaNeeds = flow.begin(all, AiAssistConsent.needsOf(r37Intent(withPage, withFile)))
      assertEquals("$app $page $file $withPage $withFile", legacy, viaNeeds)
    }
  }

  @Test fun `gli extra del risultato restano quelli che legge un'app di prima`() = runTest {
    val decided = AiAssistConsent.Step.Decided(
      AiAssistConsentState.Allowed, AiAssistConsentState.Denied, AiAssistConsentState.NotAsked,
      needs = mapOf(AiAssistError.NeedsImageEdit to AiAssistConsentState.Allowed),
    )
    val out = AiAssistConsent.resultIntent(decided)
    // Quello che legge la R37: i tre extra, coi valori di sempre.
    assertEquals("allowed", out.getStringExtra(AiAssistConsent.EXTRA_APP_CONSENT))
    assertEquals("denied", out.getStringExtra(AiAssistConsent.EXTRA_CONSENT))
    assertEquals("not_asked", out.getStringExtra(AiAssistConsent.EXTRA_FILE_CONSENT))
    // E un'app nuova con una PampAI di prima (solo i tre extra): i bisogni nuovi «non chiesti».
    val old = Intent().putExtra(AiAssistConsent.EXTRA_APP_CONSENT, "allowed").putExtra(AiAssistConsent.EXTRA_CONSENT, "not_asked")
      .putExtra(AiAssistConsent.EXTRA_FILE_CONSENT, "not_asked")
    val answer = AiAssistConsent.resultOf(Activity.RESULT_OK, old)!!
    assertEquals(AiAssistConsentAnswer(AiAssistConsentState.Allowed, AiAssistConsentState.NotAsked, AiAssistConsentState.NotAsked), answer)
    assertEquals(AiAssistConsentState.NotAsked, answer.state(AiAssistError.NeedsImageEdit))
    assertEquals(AiAssistConsentState.Allowed, AiAssistConsent.resultOf(Activity.RESULT_OK, out)!!.state(AiAssistError.NeedsImageEdit))
  }

  // ── il registro ──────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `il registro nelle SharedPreferences tiene i bisogni nuovi, li dimentica e li elenca`() {
    val store = SharedPreferencesAiAssistConsentStore(RuntimeEnvironment.getApplication(), "r38-consensi")
    store.setAppConsent(all, AiAssistConsentState.Allowed)
    newNeeds.forEach { store.setNeedConsent(keyboard, it, AiAssistConsentState.Denied) }
    newNeeds.forEach { assertEquals(AiAssistConsentState.Denied, store.needConsent(keyboard, it)) }
    // app, pagina e file passano dalle loro chiavi di sempre.
    store.setNeedConsent(all, AiAssistError.NeedsPage, AiAssistConsentState.Allowed)
    assertEquals(AiAssistConsentState.Allowed, store.pageConsent(all))
    assertEquals(AiAssistConsentState.Allowed, store.needConsent(all, AiAssistError.NeedsApp))
    assertEquals(setOf(all, keyboard), store.known())
    store.forget(keyboard)
    newNeeds.forEach { assertEquals(AiAssistConsentState.NotAsked, store.needConsent(keyboard, it)) }
    assertEquals(setOf(all), store.known())
  }

  @Test fun `un registro di prima (solo app, pagina e file) funziona come prima e per i bisogni nuovi dice non concesso`() {
    val old = object : AiAssistConsentStore {
      val map = HashMap<String, AiAssistConsentState>()
      override fun appConsent(packageName: String) = map["a$packageName"] ?: AiAssistConsentState.NotAsked
      override fun setAppConsent(packageName: String, consent: AiAssistConsentState) { map["a$packageName"] = consent }
      override fun pageConsent(packageName: String) = map["p$packageName"] ?: AiAssistConsentState.NotAsked
      override fun setPageConsent(packageName: String, consent: AiAssistConsentState) { map["p$packageName"] = consent }
      override fun forget(packageName: String) { map.keys.removeAll { it.endsWith(packageName) } }
      override fun known(): Set<String> = emptySet()
    }
    old.setNeedConsent(all, AiAssistError.NeedsApp, AiAssistConsentState.Allowed)
    assertEquals(AiAssistConsentState.Allowed, old.appConsent(all))
    // Seguito della revisione (P-31c): fail-closed, mai un'eccezione (R38P31cRobustnessTest).
    assertEquals(AiAssistConsentState.Denied, old.needConsent(all, AiAssistError.NeedsImageEdit))
    old.setNeedConsent(all, AiAssistError.NeedsImageEdit, AiAssistConsentState.Allowed)
    assertEquals(AiAssistConsentState.Denied, old.needConsent(all, AiAssistError.NeedsImageEdit))
  }

  // ── le firme di prima ────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `le firme della R37 restano nel bytecode`() {
    val state = AiAssistConsentState::class.java
    val bool = Boolean::class.javaPrimitiveType!!
    val int = Int::class.javaPrimitiveType!!
    fun ctor(cls: Class<*>, vararg p: Class<*>) = assertNotNull("${cls.simpleName}(${p.map { it.simpleName }})", runCatching { cls.getConstructor(*p) }.getOrNull())
    fun copy(cls: Class<*>, vararg p: Class<*>) = assertNotNull("${cls.simpleName}.copy(${p.map { it.simpleName }})", cls.declaredMethods.firstOrNull { it.name == "copy" && it.parameterTypes.toList() == p.toList() })
    ctor(AiAssistConsentAnswer::class.java, state, state, state)
    copy(AiAssistConsentAnswer::class.java, state, state, state)
    ctor(AiAssistConsent.Choice::class.java, String::class.java, bool, bool, bool)
    copy(AiAssistConsent.Choice::class.java, String::class.java, bool, bool, bool)
    ctor(AiAssistConsent.Step.Decided::class.java, state, state, state)
    copy(AiAssistConsent.Step.Decided::class.java, state, state, state)
    val ask = arrayOf(String::class.java, String::class.java, bool, bool, bool, int, bool, bool)
    ctor(AiAssistConsent.Step.Ask::class.java, *ask)
    copy(AiAssistConsent.Step.Ask::class.java, *ask)
    assertNotNull(AiAssistConsent::class.java.getMethod("begin", String::class.java, bool, bool))
    assertNotNull(AiAssistClient::class.java.getMethod("consentIntent", bool, bool))
    // I componentN di prima restano (il quarto di Choice e' ancora allowFile).
    assertEquals(bool, AiAssistConsent.Choice::class.java.getMethod("component4").returnType)
    assertEquals(state, AiAssistConsent.Step.Decided::class.java.getMethod("component3").returnType)
    assertEquals(bool, AiAssistConsent.Step.Ask::class.java.getMethod("component8").returnType)
    assertEquals(state, AiAssistConsentAnswer::class.java.getMethod("component3").returnType)
  }
}

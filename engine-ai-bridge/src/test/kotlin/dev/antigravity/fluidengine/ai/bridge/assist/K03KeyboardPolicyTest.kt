package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.foundation.FluidLanguage
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.63 · K-03 della tastiera, la parte di Aria: Fluid Keyboard nella tabella di `AiAssistPolicy` con gli ambiti della
 * richiesta (domande, scrittura, traduzione, dettatura per K-01, chat di testo), sempre col 5; la `.debug` firmata con
 * `pampa.jks` solo da un PampAI di sviluppo; `dictate` riservato (un PampAI che non lo sa risponde `needs_update`); il
 * foglio del sì che dice dove va il testo e cosa resta.
 */
class K03KeyboardPolicyTest {

  private val pampa = AiAssistPolicy.PampaCertSha256

  @Test fun `Fluid Keyboard e' nella tabella con gli ambiti della tastiera, sempre col 5`() {
    assertEquals("dev.pampa.keyboard", AiAssistPolicy.KeyboardPackage)
    val entry = AiAssistPolicy().entryFor("dev.pampa.keyboard")!!
    assertEquals("Fluid Keyboard", entry.name)
    assertEquals(
      // R38 · P-32 (A8): anche la modifica delle foto, solo con l'istruzione di testo.
      // R38 · P-35 (H3): immagini nelle risposte (`images`) e ricerca web di testo (`web`).
      setOf(
        AiAssistPolicy.ScopeAnswer, AiAssistPolicy.ScopeRewrite, AiAssistPolicy.ScopeTranslate,
        AiAssistPolicy.ScopeDictate, AiAssistPolicy.ScopeChat, AiAssistPolicy.ScopeImageEdit,
        AiAssistPolicy.ScopeImages, AiAssistPolicy.ScopeWeb,
      ),
      entry.scopes,
    )
    assertTrue(entry.requiresHistory)
    for (no in listOf(AiAssistPolicy.ScopeTools, AiAssistPolicy.ScopePage, AiAssistPolicy.ScopeFile, AiAssistPolicy.ScopeSummarize)) {
      assertFalse(no, AiAssistPolicy().allows("dev.pampa.keyboard", no))
    }
    // E' l'unica app che vuole sempre history; le altre restano com'erano.
    assertEquals(listOf("dev.pampa.keyboard"), AiAssistPolicy.DEFAULT.values.filter { it.requiresHistory }.map { it.packageName })
    // R36 (FW-07): anche Fluid Weather apre chat di testo, ma senza l'obbligo di history (la sua strada della 3 resta).
    assertEquals(
      setOf("dev.pampa.keyboard", "dev.pampa.fluidweather"),
      AiAssistPolicy.DEFAULT.values.filter { AiAssistPolicy.ScopeChat in it.scopes }.map { it.packageName }.toSet(),
    )
    assertEquals(AiAssistPolicy.ScopeTranslate, AiAssistPolicy.scopeFor(AiAssistTask.KindTranslate))
    // F8.64: dictate e' arrivato con K-01 (il suo metodo, non assist_ask).
    assertEquals(AiAssistPolicy.ScopeDictate, AiAssistPolicy.scopeFor(AiAssistTask.KindDictate))
  }

  @Test fun `la debug firmata con pampa_jks solo da un PampAI di sviluppo`() {
    val debug = "dev.pampa.keyboard.debug"
    assertEquals(debug, AiAssistPolicy.KeyboardDevPackage)
    assertNull(AiAssistPolicy(devBuild = false).entryFor(debug))
    assertEquals(debug, AiAssistPolicy(devBuild = true).entryFor(debug)!!.packageName)
    assertTrue(AiAssistPolicy(devBuild = true).entryFor(debug)!!.requiresHistory)
    fun accepts(devBuild: Boolean, pkg: String, cert: String): Boolean = try {
      AiAssistCallerGate.check(false, arrayOf(pkg), AiAssistPolicy(devBuild = devBuild)) { setOf(cert) }
      true
    } catch (e: SecurityException) {
      false
    }
    assertTrue("il PampAI di sviluppo (la galleria) la accetta", accepts(true, debug, pampa))
    assertFalse("un PampAI vero no", accepts(false, debug, pampa))
    assertFalse("un'altra firma no", accepts(true, debug, "00".repeat(32)))
    assertFalse("la build vera passa solo con la stessa firma di PampAI", accepts(true, "dev.pampa.keyboard", pampa))
  }

  @Test fun `assist_scope della tastiera - domande, scrittura e traduzione, history e chat, dictate non c'e' ancora`() = runTest {
    val executor = ScriptedExecutor { _, sink -> sink.text("ok") }
    val host = v5Host(executor, policy = AiAssistPolicy())
    val agreement = AiAssistProtocol.agreement(host.negotiate(AiAssistProtocol.negotiationRequest()))!!
    val status = AiAssistProtocol.statusOf(host.scope(Kbd.caller, AiAssistProtocol.scopeRequest(5)), "p", agreement)
    assertEquals(5, status.protocol)
    assertEquals(setOf(AiAssistTask.KindAnswer, AiAssistTask.KindRewrite, AiAssistTask.KindTranslate), status.tasks)
    assertTrue(status.history && status.chats)
    assertFalse(status.tools || status.page)
    assertEquals(AiAssistConsentState.Allowed, status.appConsent)
    // A chi chiede la 3: niente translate, niente history.
    val v3 = host.scope(Kbd.caller, AiAssistProtocol.scopeRequest(3))
    assertNull(v3["history"])
    assertFalse((v3["tasks"].toString()).contains("translate"))
    // dictate: un compito che questo PampAI non sa fare.
    val dictate = v5Json(none(AiAssistTask("dictate", "testo detto")))
    assertEquals(AiAssistError.NeedsUpdate, host.ask(Kbd.caller, dictate, null).response.errorCode())
    advanceUntilIdle()
    assertTrue(executor.calls.isEmpty())
  }

  @Test fun `il foglio del si' dice che il testo va al servizio scelto in PampAI e cosa resta`() = runTest {
    val host = v5Host(ScriptedExecutor { _, _ -> }, consents = InMemoryAiAssistConsentStore(), policy = AiAssistPolicy())
    val ask = AiAssistConsent(host).begin("dev.pampa.keyboard") as AiAssistConsent.Step.Ask
    assertTrue(ask.askApp && ask.history)
    // F8.64 (K-01): la tastiera detta, e il foglio dice anche dell'audio e delle parole per dettare.
    assertTrue(ask.dictation)
    assertEquals(
      "Fluid Keyboard vuole usare Aria. Il testo che le mandi, l'audio delle dettature e le parole che usi per dettare " +
        "vanno al servizio di IA scelto in PampAI, con la tua chiave, e quel servizio può avere regole sue di " +
        "conservazione. PampAI cancella l'audio appena l'ha trascritto. In PampAI restano solo le chat di «Chiedi ad " +
        "Aria», per continuarle lì; dettature, correzioni, traduzioni e il resto non restano. Consenti?",
      ask.question(FluidLanguage.Italian),
    )
    // La prima domanda prima del sì: consent_required, e niente parte.
    val json: JsonObject = v5Json(none(AiAssistTask.proofread("testo")))
    val refused = AiAssistProtocol.errorOf(host.ask(Kbd.caller, json, null).response)!!
    assertEquals(AiAssistError.ConsentRequired, refused.code)
    assertEquals(setOf(AiAssistError.NeedsApp), refused.needs)
    assertEquals(JsonPrimitive(5), json["protocol"])
  }
}

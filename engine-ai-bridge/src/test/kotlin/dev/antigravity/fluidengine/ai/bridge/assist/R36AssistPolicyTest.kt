package dev.antigravity.fluidengine.ai.bridge.assist

import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R36 · FW-07 e PN-03 · La tabella di serie di `AiAssistPolicy`: Fluid Weather risponde coi suoi strumenti e la pagina
 * **e apre chat di testo** (`chat`, protocollo 5) senza l'obbligo di `history` della tastiera, cosi' le sue domande della
 * 3 restano come prima; Pampa Notes ha tutti gli ambiti di testo **e il file aperto** (`file`, protocollo 4).
 */
class R36AssistPolicyTest {

  private val weather = "dev.pampa.fluidweather"
  private val notes = "dev.pampa.pampanotes"

  @Test fun `Fluid Weather - risposte, strumenti, pagina e chat di testo, senza obbligo di history`() {
    val entry = AiAssistPolicy().entryFor(weather)!!
    assertEquals("Fluid Weather", entry.name)
    assertEquals(
      setOf(AiAssistPolicy.ScopeAnswer, AiAssistPolicy.ScopeTools, AiAssistPolicy.ScopePage, AiAssistPolicy.ScopeChat),
      entry.scopes,
    )
    // requiresHistory rifiuterebbe le sue domande della 3 (le risposte coi suoi strumenti e la pagina): resta spento.
    assertFalse(entry.requiresHistory)
    assertFalse(AiAssistPolicy.ScopeFile in entry.scopes)
    assertNull("la .debug solo con un ospite di sviluppo", AiAssistPolicy().entryFor("$weather.debug"))
    assertTrue(AiAssistPolicy.ScopeChat in AiAssistPolicy(devBuild = true).entryFor("$weather.debug")!!.scopes)
  }

  @Test fun `Fluid Weather - il 5 annuncia le chat e ne apre una, la 3 resta aperta`() = runTest {
    val caller = AiAssistCaller(weather, "Fluid Weather")
    val consents = InMemoryAiAssistConsentStore().apply { setAppConsent(weather, AiAssistConsentState.Allowed) }
    val texts = AiAssistTextChats(InMemoryAiAssistChatStore())
    val recorded = InMemoryAiAssistHistory()
    val executor = ScriptedExecutor { _, sink -> delay(10); sink.text("Domani piove.") }
    val host = v5Host(executor, history = recorded, texts = texts, consents = consents, policy = AiAssistPolicy())

    val agreement = AiAssistProtocol.agreement(host.negotiate(AiAssistProtocol.negotiationRequest()))!!
    val status = AiAssistProtocol.statusOf(host.scope(caller, AiAssistProtocol.scopeRequest(5)), "p", agreement)
    assertEquals(5, status.protocol)
    assertTrue(status.history && status.chats)
    assertTrue(status.tools && status.page)
    assertTrue(AiAssistTask.KindAnswer in status.tasks)

    val made = host.ask(caller, v5Json(full("Pioverà domani?")), RecordingListener({ testScheduler.currentTime }))
    val chatId = AiAssistProtocol.chatIdOf(made.response)
    assertNotNull("la chat di testo nasce", chatId)
    advanceUntilIdle()
    assertTrue(texts.chats.get(chatId!!)!!.text)
    assertTrue(AiAssistProtocol.chatInfoOf(host.chat(caller, AiAssistProtocol.chatRequest(chatId))).exists)

    // La strada della 3: una domanda coi suoi strumenti passa ancora, e resta in «Dalle app».
    val listener = RecordingListener({ testScheduler.currentTime })
    val v3 = host.ask(caller, askJson(AiAssistRequest(AiAssistTask.answer("Che tempo fa?"), language = "it")), listener)
    assertNull(v3.response.errorCode())
    assertNotNull(v3.requestId)
    advanceUntilIdle()
    assertTrue(listener.progress().done)
    assertEquals(1, recorded.entries().size)
  }

  @Test fun `Pampa Notes - tutti gli ambiti di testo e il file aperto`() = runTest {
    val entry = AiAssistPolicy().entryFor(notes)!!
    assertEquals(AiAssistPolicy.AllScopes + AiAssistPolicy.ScopeFile + AiAssistPolicy.ScopeTranscribe + AiAssistPolicy.ScopeCorrect, entry.scopes)
    assertFalse(entry.requiresHistory)
    val consents = InMemoryAiAssistConsentStore().apply { setAppConsent(notes, AiAssistConsentState.Allowed) }
    val kit = FilesKit()
    try {
      val host = v5Host(ScriptedExecutor { _, sink -> sink.text("ok") }, consents = consents, files = kit.host, policy = AiAssistPolicy())
      val scope = host.scope(AiAssistCaller(notes, "Pampa Notes"), AiAssistProtocol.scopeRequest(AiAssistProtocol.PROTOCOL_FILES))
      assertNotNull("il blocco dei file per la 4", scope["files"])
      // Il sì per i file si chiede a parte.
      assertFalse(AiAssistProtocol.filesOf(scope["files"] as? kotlinx.serialization.json.JsonObject)!!.consent == AiAssistConsentState.Allowed)
    } finally {
      kit.dir.deleteRecursively()
    }
  }
}

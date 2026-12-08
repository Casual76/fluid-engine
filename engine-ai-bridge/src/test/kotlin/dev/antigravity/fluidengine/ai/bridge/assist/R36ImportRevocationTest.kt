package dev.antigravity.fluidengine.ai.bridge.assist

import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R36 · P-30b · Il «no» a un'app ([AiAssistHost.setAppConsent] con [AiAssistConsentState.Denied]) e la fine di
 * un'importazione della stessa app (`AiAssistChatImporter.saveComplete`) vanno uno dopo l'altro: un filo gia' ricomposto
 * dalla casella delle importazioni ma non ancora accolto, quando arriva il no, non entra piu'; un salvataggio gia'
 * cominciato finisce prima che il no ritorni, e dopo il no non entra niente.
 */
class R36ImportRevocationTest {

  private val policy = AiAssistPolicy(
    apps = mapOf(Apps.School to AiAssistPolicy.Entry(Apps.School, "Scuola", setOf(AiAssistPolicy.ScopeImport))),
  )

  private fun thread(id: String) = AiAssistImportThread(id, "Titolo", 1, 3, listOf(
    AiAssistImportTurn(AiAssistImportRole.User, "Domanda", 1, requestId = "r-1", outcome = "ok"),
    AiAssistImportTurn(AiAssistImportRole.Assistant, "Risposta", 2, requestId = "r-1", outcome = "ok"),
  ))

  private fun raw(thread: AiAssistImportThread): String =
    AiAssistImportProtocol.json(AiAssistImportProtocol.plan(thread)!!.single()).toString()

  private fun consents() = InMemoryAiAssistConsentStore().apply { setAppConsent(Apps.School, AiAssistConsentState.Allowed) }

  private fun refusal(reply: JsonObject): AiAssistError? = AiAssistImportProtocol.failureOf(reply)

  @Test fun `un filo ricomposto dopo il cancello ma prima del salvataggio non entra se intanto arriva il no`() {
    val store = InMemoryAiAssistChatImporter()
    lateinit var host: AiAssistHost
    var armed = false
    // L'orologio della casella gira dopo il cancello dell'ingresso e prima che il filo sia ricomposto e accolto: e'
    // il punto in cui arriva il no.
    host = AiAssistHost(
      ScriptedExecutor { _, _ -> error("nessuna domanda") }, consents(), policy,
      clock = {
        if (armed) {
          armed = false
          host.setAppConsent(Apps.School, AiAssistConsentState.Denied)
        }
        0L
      },
    )
    armed = true
    val reply = host.importChats(Apps.School, raw(thread("uno")), store)

    assertFalse("il no e' arrivato", armed)
    assertNull("il filo non e' stato accolto", store.get(Apps.School, "uno"))
    assertEquals(AiAssistError.NotAuthorized, refusal(reply)?.code)
    // Lo stesso filo, rimandato, resta fuori.
    assertEquals(AiAssistError.NotAuthorized, refusal(host.importChats(Apps.School, raw(thread("uno")), store))?.code)
    assertNull(store.get(Apps.School, "uno"))
    // Col sì di nuovo entra.
    host.setAppConsent(Apps.School, AiAssistConsentState.Allowed)
    assertNull(refusal(host.importChats(Apps.School, raw(thread("uno")), store)))
    assertNotNull(store.get(Apps.School, "uno"))
  }

  @Test fun `il no aspetta il salvataggio gia' cominciato, e dopo il no non entra niente`() {
    val inner = InMemoryAiAssistChatImporter()
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
    val importer = AiAssistChatImporter { owner, thread ->
      if (thread.externalId == "lento") {
        entered.countDown()
        check(release.await(5, TimeUnit.SECONDS))
      }
      inner.saveComplete(owner, thread)
    }
    val host = AiAssistHost(ScriptedExecutor { _, _ -> error("nessuna domanda") }, consents(), policy)

    val slow = FutureTask { host.importChats(Apps.School, raw(thread("lento")), importer) }
    thread(isDaemon = true) { slow.run() }
    assertTrue(entered.await(5, TimeUnit.SECONDS))

    val revoke = FutureTask { host.setAppConsent(Apps.School, AiAssistConsentState.Denied) }
    thread(isDaemon = true) { revoke.run() }
    // Il salvataggio in corso tiene il no in attesa: le due cose non si accavallano.
    Thread.sleep(200)
    assertFalse("il no non torna mentre il filo si salva", revoke.isDone)
    assertEquals(AiAssistConsentState.Allowed, host.consents.appConsent(Apps.School))

    release.countDown()
    assertNull(refusal(slow.get(5, TimeUnit.SECONDS)))
    revoke.get(5, TimeUnit.SECONDS)
    assertNotNull("salvato prima del no", inner.get(Apps.School, "lento"))
    assertEquals(AiAssistConsentState.Denied, host.consents.appConsent(Apps.School))

    // Dopo il no un altro filo non entra.
    assertEquals(AiAssistError.NotAuthorized, refusal(host.importChats(Apps.School, raw(thread("dopo")), importer))?.code)
    assertNull(inner.get(Apps.School, "dopo"))
  }
}

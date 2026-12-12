package dev.antigravity.fluidengine.ai.bridge.assist

import android.content.pm.PackageManager
import android.os.Binder
import android.os.Bundle
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class R38P40ReviewTest {
  private val input = AiAssistCorrectRequest(listOf(AiAssistCorrectSegment("x", "ciao ciao ciao")), "it")

  @Test fun occorrenzeConUnaParolaInComuneAncheSulFilo() = runTest {
    fun item(n: Int?) = buildJsonObject {
      put("segment", "x"); put("from", "ciao ciao"); put("to", "Ciao ciao")
      n?.let { put("occurrence", it) }
    }
    val raw = buildJsonObject { put("replacements", JsonArray(listOf(item(null), item(2), item(1)))) }
    val client = p7Client(p7Host(AiAssistCorrectHost({ _, _, _ ->
      AiAssistCorrectOutput(raw.toString(), AiAssistCorrectionReceipt("sintetico", "free", true))
    }, this)))
    val answer = client.correctTranscript(input)
    assertEquals(2, answer.replacements.single().occurrence)
    assertEquals(mapOf("ambiguous" to 1, "overlap" to 1), answer.rejected)
  }

  @Test fun soloCorrezioneConBudget() = runTest {
    val part = AiAssistCorrectHost({ _, _, _ -> error("nessuna chiamata") },
      AiAssistCorrectionBudget { pkg, _ -> assertEquals(NotesP7, pkg); AiAssistBudgetStatus(12, 100, "EUR") }, this)
    val host = p7Host(part)
    val client = p7Client(host)
    assertTrue(client.check().correctionAvailable)
    assertEquals(12L, client.budgetStatus(kind = "correct").spentMicros)
  }

  @Test fun dueRegistriEConsensiIndipendenti() = runTest {
    scenario {
      var reads = 0
      val correct = AiAssistCorrectHost({ _, _, _ -> error("nessuna chiamata") },
        AiAssistCorrectionBudget { _, _ -> reads++; AiAssistBudgetStatus(7, null, "EUR") }, scope)
      val both = AiAssistHost(ScriptedExecutor { _, _ -> }, consent, scope = scope,
        texts = AiAssistTextChats(InMemoryAiAssistChatStore()), parts = listOf(correct, worker), results = results)
      val c = scope.p7Client(both)
      both.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Denied)
      assertEquals(7L, c.budgetStatus(kind = "correct").spentMicros)
      assertTrue(runCatching { c.budgetStatus() }.isFailure)
      both.setNeedConsent(NotesP7, "transcribe", AiAssistConsentState.Allowed)
      both.setNeedConsent(NotesP7, "correct", AiAssistConsentState.Denied)
      assertEquals(0L, c.budgetStatus().spentMicros)
      assertTrue(runCatching { c.budgetStatus(kind = "correct") }.isFailure)
      assertTrue(runCatching { c.budgetStatus(kind = "altro") }.isFailure)
      assertEquals(1, reads)
    }
  }

  @Test fun gettoneDiVitaSoloPerLaCorrezioneBreve() = runTest {
    val part = AiAssistCorrectHost({ _, _, _ ->
      AiAssistCorrectOutput("""{"replacements":[]}""", AiAssistCorrectionReceipt("sintetico", "free", true))
    }, this)
    val graph = p7Host(part)
    val provider = object : AiAssistHostProvider() {
      override fun host() = graph
      override fun packagesForUid(uid: Int) = arrayOf(NotesP7)
      override fun compareSignatures(callingUid: Int, ownUid: Int) = PackageManager.SIGNATURE_MATCH
    }
    var attempts = 0
    var closed = false
    val info = AiAssistHostInfo("dev.pampa.pampai", "dev.pampa.pampai.ai.assist", 71)
    val client = AiAssistClient(AiAssistClientConfig(), { AiAssistClient.Located.Found(info) }, AiAssistConnector {
      object : AiAssistConnection {
        override fun close() { closed = true }
        override fun call(method: String, json: JsonObject, onBatch: ((String) -> Unit)?, onHostDied: (() -> Unit)?): AiAssistReply {
          val reply = provider.call(method, null, Bundle().apply {
            putString(AiAssistProtocol.KEY_JSON, json.toString())
            if (onBatch != null) putBinder(AiAssistProtocol.KEY_CALLBACK, Binder())
          })
          val token = reply.getBinder(AiAssistProtocol.KEY_TOKEN)
          if (method == "correct_transcript") {
            attempts++
            assertNotNull(token)
            onHostDied!!()
          } else assertNull(token)
          return AiAssistReply.Ok(AiAssistProtocol.parse(reply.getString(AiAssistProtocol.KEY_JSON)))
        }
      }
    }, StandardTestDispatcher(testScheduler))
    val error = runCatching { client.correctTranscript(input) }.exceptionOrNull()
    if (error !is AiAssistException) throw error ?: AssertionError()
    assertEquals("interrupted", error.error.code)
    assertEquals(1, attempts)
    assertTrue(closed)
  }
}

package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R7-C4 (review R7, W4 1 e 3) · Il ponte di Aria quando l'archivio di PampAI sbaglia.
 *
 * - W4 1: una chat nuova della tastiera che il registro non scrive non lascia la domanda aperta. Prima due errori di
 *   scrittura occupavano i due posti della tastiera e, a registro tornato a posto, una domanda nuova riceveva `busy`.
 * - W4 3: una dettatura parte solo con la ricevuta iniziale scritta, e una lettura delle ricevute fallita non conta come
 *   «nessuna ricevuta». Prima la stessa operazione poteva chiamare due volte il servizio di pulizia.
 */
class R7c4BridgeTest {

  /** Un registro delle chat che lancia `IOException` alle prime [failures] scritture, poi funziona. */
  private class FlakyChats(var failures: Int) : AiAssistChatStore {
    val inner = InMemoryAiAssistChatStore()
    override fun get(chatId: String): AiAssistChatRecord? = inner.get(chatId)
    override fun put(record: AiAssistChatRecord) {
      if (failures > 0) { failures--; throw IOException("disco") }
      inner.put(record)
    }
    override fun remove(chatId: String) = inner.remove(chatId)
    override fun all(): List<AiAssistChatRecord> = inner.all()
  }

  /** Le ricevute della dettatura con le scritture (e, a richiesta, le letture) che lanciano finche' non si rimettono. */
  private class FlakyReceipts : AiAssistDictationReceipts {
    val inner = InMemoryAiAssistDictationReceipts()
    var writes = false
    var reads = true
    override fun get(key: String): AiAssistDictationReceipt? = if (reads) inner.get(key) else throw IOException("disco")
    override fun put(receipt: AiAssistDictationReceipt) = if (writes) inner.put(receipt) else throw IOException("disco")
    override fun all(): List<AiAssistDictationReceipt> = inner.all()
    override fun removeBefore(millis: Long) = inner.removeBefore(millis)
  }

  /**
   * La domanda come la vede l'app: il provider (`AiAssistHostProvider.call`) trasforma un'eccezione dell'ospite in
   * `failed`. Sulla base la scrittura fallita usciva dall'ospite come eccezione.
   */
  private fun askAsApp(host: AiAssistHost, json: kotlinx.serialization.json.JsonObject, listener: AiAssistListener?): AiAssistHost.AskOutcome =
    try {
      host.ask(Kbd.caller, json, listener)
    } catch (e: IOException) {
      AiAssistHost.AskOutcome(AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.Failed)), null)
    }

  @Test fun `una chat che il registro non scrive non tiene occupata Aria`() = runTest {
    val chats = FlakyChats(failures = 2)
    val texts = AiAssistTextChats(chats)
    val executor = ScriptedExecutor { _, sink -> delay(10); sink.text("Fatto.") }
    val host = v5Host(executor, texts = texts)

    // Due tentativi (Riprova) con il registro che non scrive: ognuno e' un errore suo.
    repeat(2) {
      val out = askAsApp(host, v5Json(full("Domanda $it")), RecordingListener({ testScheduler.currentTime }))
      assertEquals(AiAssistError.Failed, out.response.errorCode())
    }
    advanceUntilIdle()
    assertTrue("l'esecutore non e' mai partito", executor.calls.isEmpty())
    assertTrue("nessuna chat in attesa rimasta", chats.all().isEmpty())

    // Il registro torna a posto: una domanda nuova entra (prima: `busy`, i due posti della tastiera occupati).
    val l = RecordingListener({ testScheduler.currentTime })
    val third = host.ask(Kbd.caller, v5Json(full("Domanda nuova")), l)
    assertNull("niente busy", third.response.errorCode())
    assertNotNull(third.requestId)
    advanceUntilIdle()
    assertTrue(l.progress().done)
    assertEquals(1, executor.calls.size)
    assertTrue(chats.all().single().ready)
  }

  @Test fun `lo stesso invio dopo un errore del registro riparte da capo, una volta sola`() = runTest {
    val chats = FlakyChats(failures = 1)
    val executor = ScriptedExecutor { _, sink -> delay(10); sink.text("Fatto.") }
    val host = v5Host(executor, texts = AiAssistTextChats(chats))
    val json = v5Json(full("Una volta sola"))
    assertEquals(AiAssistError.Failed, askAsApp(host, json, null).response.errorCode())
    // Lo stesso sendId: la domanda fallita non e' «gia' partita», quindi entra adesso, e il doppione resta la stessa.
    val a = host.ask(Kbd.caller, json, RecordingListener({ testScheduler.currentTime }))
    val b = host.ask(Kbd.caller, json, RecordingListener({ testScheduler.currentTime }))
    assertNotNull(a.requestId)
    assertEquals(a.requestId, b.requestId)
    advanceUntilIdle()
    assertEquals(1, executor.calls.size)
  }

  @Test fun `la dettatura senza ricevuta scritta non parte e non ripete la pulizia`() = runTest {
    val kit = DictKit(caps = null)
    val receipts = FlakyReceipts()
    val parts = AiAssistDictationHost(kit.transcriber, kit.files, DirectoryAiAssistAudioTemps(kit.dir), receipts)
    val executor = cleaner()
    val host = AiAssistHost(
      executor, Dict.consents(), Dict.policy, AiAssistLimits(), { dev.antigravity.fluidengine.ai.bridge.ReadyState(true) },
      this, clock = { testScheduler.currentTime }, wallClock = { 1_764_000_000_000L + testScheduler.currentTime },
      io = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler), texts = AiAssistTextChats(InMemoryAiAssistChatStore()),
      dictation = parts,
    )
    val json = dictJson(AiAssistDictationRequest(text = "ehm allora domani alle cinque"))

    // L'archivio delle ricevute non scrive: la dettatura non parte (prima partiva, e la pulizia costava).
    val first = host.dictate(Kbd.caller, json, RecordingListener({ testScheduler.currentTime }))
    advanceUntilIdle()
    val afterFirst = executor.calls.size

    // L'archivio torna a scrivere; PampAI riparte (un ospite nuovo con le stesse ricevute) e la stessa operazione arriva
    // di nuovo: la pulizia in tutto una volta sola.
    receipts.writes = true
    val restarted = AiAssistHost(
      executor, Dict.consents(), Dict.policy, AiAssistLimits(), { dev.antigravity.fluidengine.ai.bridge.ReadyState(true) },
      this, clock = { testScheduler.currentTime }, wallClock = { 1_764_000_000_000L + testScheduler.currentTime },
      io = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler), texts = AiAssistTextChats(InMemoryAiAssistChatStore()),
      dictation = parts,
    )
    restarted.dictate(Kbd.caller, json, RecordingListener({ testScheduler.currentTime }))
    advanceUntilIdle()
    assertEquals("prima della correzione: due pulizie", 1, executor.calls.size)
    assertEquals("la prima non e' mai partita", 0, afterFirst)
    assertEquals(AiAssistError.Failed, first.response.errorCode())

    // Le ricevute non si leggono: non si sa se e' gia' passata, quindi niente riparte.
    receipts.reads = false
    val again = AiAssistHost(
      executor, Dict.consents(), Dict.policy, AiAssistLimits(), { dev.antigravity.fluidengine.ai.bridge.ReadyState(true) },
      this, clock = { testScheduler.currentTime }, wallClock = { 1_764_000_000_000L + testScheduler.currentTime },
      io = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler), texts = AiAssistTextChats(InMemoryAiAssistChatStore()),
      dictation = parts,
    )
    assertEquals(AiAssistError.Failed, again.dictate(Kbd.caller, json, RecordingListener({ testScheduler.currentTime })).response.errorCode())
    advanceUntilIdle()
    assertEquals(1, executor.calls.size)
  }
}

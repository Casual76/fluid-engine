package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.ByteArrayInputStream
import java.io.InputStream
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R6 · C2 (review R6, W2 Sol 3) · Alla riapertura dell'app, una domanda sul file che PampAI non tiene piu' si riprende dal
 * risultato salvato **della stessa domanda**. Prima il cliente prendeva l'ultima risposta della chat senza guardare di
 * quale domanda fosse: una seconda domanda fallita prima del modello (il file cambiato, la sorgente chiusa) ricompariva
 * «riuscita» con la risposta della prima. Ora il risultato salvato porta l'identita' della domanda; se non e' il suo,
 * l'interruzione. L'ultima risposta della chat resta un'informazione a parte (`chatInfo`).
 */
class R6c2ResumeTest {

  private val info = AiAssistHostInfo("dev.pampa.pampai", "dev.pampa.pampai.ai.assist", 10_123)

  /** L'app che manda: gli indirizzi li fa il registro vero, letto dall'ospite come farebbe PampAI. */
  private class AppSide(val kit: FilesKit) {
    val timers = ManualTimers { 0L }
    val registry = AiAssistAttachmentRegistry(
      authority = "${Archive.Pkg}.ai.attach",
      schedule = { d, t -> timers.schedule(d, t) },
      run = { it() },
    )
    val attacher = AiAssistAttacher { source, host -> registry.offer(source, host.packageName, host.uid) }
    val reader: AiAssistFileReader = object : AiAssistFileReader {
      override fun providerOwner(authority: String): String? = kit.archive.providerOwner(authority)
      override fun open(uri: String): AiAssistIncoming {
        val token = registry.tokenOf(uri) ?: throw java.io.FileNotFoundException()
        return registry.open(token, 10_123) { val p = TestPipe(); p.incoming() to p }
      }
    }
  }

  private fun TestScope.client(connector: AiAssistConnector, attacher: AiAssistAttacher) =
    AiAssistClient(AiAssistClientConfig(), { AiAssistClient.Located.Found(info) }, connector, StandardTestDispatcher(testScheduler), attacher = attacher)

  private fun pdfFile(bytes: ByteArray = fakePdf(3), size: Long? = bytes.size.toLong(), pages: AiAssistPageRange? = null) =
    AiAssistFile("Contratto affitto.pdf", AiAssistFileTypes.Pdf, AiAssistFileForm.Original, object : AiAssistFileSource() {
      override val size: Long? = size
      override fun open(): InputStream = ByteArrayInputStream(bytes)
    }, pages)

  @Test fun `una seconda domanda fallita prima del modello, alla riapertura - l'interruzione, non la risposta della prima`() = runTest {
    val kit = FilesKit(Caps.readsPdf)
    val app = AppSide(kit)
    val executor = ScriptedExecutor { _, sink -> sink.text("Risposta a prima.") }
    val host = AiAssistHost(executor, Archive.consents(), Archive.policy, AiAssistLimits(), scope = this, clock = { testScheduler.currentTime },
      wallClock = { 1_764_000_000_000L + testScheduler.currentTime }, files = AiAssistFileHost(kit.chats, kit.storage, kit.pdf, app.reader, kit.models),
      io = StandardTestDispatcher(testScheduler))
    val c = client(DirectConnector(host, Archive.caller), app.attacher)

    // La prima domanda sul PDF riesce.
    val first = (c.start(AiAssistRequest(AiAssistTask.answer("prima"), chat = AiAssistChat.New, file = pdfFile(), language = "it")) as AiAssistStart.Started).ticket
    advanceUntilIdle()
    assertTrue(c.observe(first).toList().last().done)

    // La seconda chiede altre pagine dello stesso PDF (un rimando che l'ospite accetta), ma il file e' cambiato: il peso
    // detto non torna coi byte. Cade nel trasferimento, prima del modello.
    val bytes = fakePdf(3)
    val again = pdfFile(bytes, size = bytes.size + 500L, pages = AiAssistPageRange(2, 3, 3))
    val started = c.start(AiAssistRequest(AiAssistTask.answer("seconda"), chat = AiAssistChat.Existing(first.chatId!!), file = again, language = "it"))
    assertTrue("la seconda parte: ${(started as? AiAssistStart.Refused)?.error?.code}", started is AiAssistStart.Started)
    val second = (started as AiAssistStart.Started).ticket
    advanceUntilIdle()
    assertEquals("il modello e' stato chiamato una volta sola", 1, executor.calls.size)

    // L'app viene ricreata oltre il minuto in cui PampAI tiene la domanda: un cliente nuovo osserva il secondo biglietto.
    advanceTimeBy(120_000)
    val reopened = client(DirectConnector(host, Archive.caller), app.attacher).observe(second).toList().last()
    // Prima: done = true con «Risposta a prima.».
    assertFalse("la seconda non e' riuscita", reopened.done)
    assertEquals(AiAssistError.Interrupted, reopened.error?.code)
    assertFalse("niente risposta della prima: ${reopened.text}", reopened.text.contains("Risposta a prima."))

    // La prima, riaperta, ha ancora la sua risposta.
    val firstAgain = client(DirectConnector(host, Archive.caller), app.attacher).observe(first).toList().last()
    assertTrue(firstAgain.done)
    assertEquals("Risposta a prima.", firstAgain.text)
    assertNull(firstAgain.error)
    // L'ultima risposta della chat resta un'informazione a parte: c'e', ed e' quella della prima.
    val chat = client(DirectConnector(host, Archive.caller), app.attacher).chatInfo(first.chatId!!)
    assertEquals("prima", chat.last?.question)
    assertEquals("Risposta a prima.", chat.last?.answer)
  }

  @Test fun `il risultato salvato porta sul filo l'identita' della domanda, e uno di un ospite di prima non ce l'ha`() {
    val info = AiAssistChatInfo(true, filePresent = true, questions = 1, last = AiAssistChatLast("prima", "Risposta a prima.", AiAssistHistoryEntry.OutcomeDone, requestId = "richiesta-1"))
    assertEquals(info.last, AiAssistProtocol.chatInfoOf(AiAssistProtocol.chatResponse(info)).last)
    // Un ospite della tappa 2 di F9.13 manda l'ultima risposta senza l'identita': per la ripresa non vale.
    val old = AiAssistProtocol.chatInfoOf(
      AiAssistProtocol.parse("""{"exists":true,"file":"present","questions":1,"last":{"question":"prima","answer":"Risposta a prima.","outcome":"done"}}"""),
    )
    assertEquals("Risposta a prima.", old.last?.answer)
    assertNull(old.last?.requestId)
  }
}

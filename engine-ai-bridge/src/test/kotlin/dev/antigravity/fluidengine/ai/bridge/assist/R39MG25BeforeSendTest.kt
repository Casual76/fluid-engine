package dev.antigravity.fluidengine.ai.bridge.assist

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.Continuation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.single
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class R39MG25BeforeSendTest {
  private val page = AiAssistRequest(AiAssistTask.answer("Quali foto?"), page = AiAssistPage("Foto"), language = "it")
  private val sendId = AiAssistChatIds.next()
  private var sourceCloses = 0
  private val source = object : AiAssistFileSource() {
    override val size = 10L
    override fun open() = error("il file non deve essere letto")
    override fun close() { sourceCloses++ }
  }
  private val withFile = page.copy(
    page = null, chat = AiAssistChat.New,
    file = AiAssistFile("foto.jpg", AiAssistFileTypes.Jpeg, AiAssistFileForm.Original, source),
  )
  private val registry = AiAssistAttachmentRegistry("foto.ai.attach", schedule = ManualTimers { 0L }::schedule)
  private var handle: AiAssistAttachmentHandle? = null
  private var opens = 0
  private var closes = 0
  private var negotiations = 0
  private var loseFirst = false
  private var loseAll = false
  private var refuseSecondOpen = false
  private val asks = mutableListOf<JsonObject>()
  private val sendThreads = mutableListOf<Thread>()
  private var onLocate = {}
  private var onOpen = {}
  private var onNegotiate = {}

  // Risposta immediata e riconoscibile anche se parte una domanda di troppo.
  private val client = AiAssistClient(
    AiAssistClientConfig(),
    locate = { onLocate(); AiAssistClient.Located.Found(AiAssistHostInfo("pampai", "pampai.ai.assist", 123)) },
    connector = AiAssistConnector {
      onOpen()
      if (refuseSecondOpen && opens == 1) return@AiAssistConnector null
      opens++
      object : AiAssistConnection {
        override fun call(method: String, json: JsonObject, onBatch: ((String) -> Unit)?, onHostDied: (() -> Unit)?): AiAssistReply =
          when (method) {
            AiAssistProtocol.METHOD_NEGOTIATE -> {
              negotiations++
              onNegotiate()
              AiAssistReply.Ok(AiAssistProtocol.negotiate(json, files = true))
            }
            AiAssistProtocol.METHOD_ASK -> {
              asks += json
              sendThreads += Thread.currentThread()
              if (loseAll || loseFirst && asks.size == 1) AiAssistReply.Failed else AiAssistReply.Denied
            }
            else -> error("chiamata inattesa $method")
          }

        override fun close() { closes++ }
      }
    },
    io = Dispatchers.IO,
    attacher = AiAssistAttacher { file, host -> registry.offer(file, host.packageName, host.uid).also { handle = it } },
  )

  private fun assertClosed(sends: Int = 0, connections: Int = 1) {
    assertEquals("assist_ask", sends, asks.size)
    assertEquals(connections, opens)
    assertEquals(opens, closes)
  }

  private fun assertFileClosed() {
    assertEquals(AiAssistAttachmentHandle.State.Closed, handle?.state)
    assertEquals(0, registry.live())
    assertEquals(1, sourceCloses)
  }

  @Test fun paginaNascostaDuranteLaNegoziazione() = runBlocking {
    val negotiating = CompletableDeferred<Unit>()
    val resume = CountDownLatch(1)
    var allowed = true
    onNegotiate = {
      negotiating.complete(Unit)
      check(resume.await(15, TimeUnit.SECONDS))
    }
    val result = async { client.ask(page, sendId, beforeSend = { allowed }).single() }
    try {
      withTimeout(10_000) { negotiating.await() }
      allowed = false
    } finally {
      resume.countDown()
    }
    val last = result.await()
    assertClosed()
    assertTrue(last.finished)
    assertEquals("withdrawn", last.error?.code)
    assertFalse(last.retryable)
  }

  @Test fun eccezioneNelControlloDiAsk() = runBlocking {
    val last = client.ask(page, sendId) { error("dettaglio privato") }.single()
    assertClosed()
    assertEquals(AiAssistError(AiAssistError.Withdrawn), last.error)
  }

  @Test fun eccezioneNelControlloDiStartChiudeAncheIlFile() = runBlocking {
    val result = client.start(withFile, sendId) { error("dettaglio privato") }
    assertClosed()
    assertFileClosed()
    assertEquals(AiAssistError(AiAssistError.Withdrawn), (result as AiAssistStart.Refused).error)
  }

  @Test fun rispostaPersaIlSecondoControlloFermaIlReinvio() = runBlocking {
    loseFirst = true
    val checks = mutableListOf<Thread>()
    val result = client.start(withFile, sendId) {
      checks += Thread.currentThread()
      checks.size == 1
    }
    assertClosed(sends = 1, connections = 2)
    assertFileClosed()
    assertEquals(2, checks.size)
    assertEquals(sendThreads.single(), checks.first())
    // R39-AB: il primo invio puo' essere arrivato. «Invio interrotto» sarebbe falso.
    assertUnknown((result as AiAssistStart.Refused).error)
  }

  private fun assertUnknown(error: AiAssistError?) {
    assertEquals(AiAssistError(AiAssistError.Interrupted, reason = AiAssistError.ReasonSendUnknown), error)
    assertFalse("nessun «Riprova»: potrebbe pagare due volte", error!!.retryable)
    assertEquals("Aria potrebbe aver ricevuto la domanda. Se la rifai potresti pagare due volte.", error.message("it"))
    assertEquals("Aria may have received the question. Asking again could cost you twice.", error.message("en"))
  }

  @Test fun rispostaPersaDueVolteOSenzaRiconnessioneNonSiSa() = runBlocking {
    loseAll = true
    assertUnknown((client.start(withFile, sendId) as AiAssistStart.Refused).error)
    assertClosed(sends = 2, connections = 2)
    assertFileClosed()
    asks.clear(); opens = 0; closes = 0
    assertUnknown(client.ask(page, sendId).single().error)
    assertClosed(sends = 1)
    asks.clear(); opens = 0; closes = 0
    refuseSecondOpen = true
    assertUnknown((client.start(withFile, sendId) as AiAssistStart.Refused).error)
    assertClosed(sends = 1)
  }

  @Test fun primaDiOgniInvioResta_Withdrawn() = runBlocking {
    assertEquals(AiAssistError(AiAssistError.Withdrawn), (client.start(withFile, sendId) { false } as AiAssistStart.Refused).error)
    assertClosed()
    assertTrue("una domanda fermata a meta' si puo' ancora riprovare", AiAssistError(AiAssistError.Interrupted).retryable)
  }

  @Test fun askControllaUnaVoltaSulFiloDiInvio() = runBlocking {
    val checks = mutableListOf<Thread>()
    val last = client.ask(page, sendId) { checks += Thread.currentThread(); true }.single()
    assertClosed(sends = 1)
    assertEquals(sendThreads, checks)
    assertEquals(AiAssistError.NotAuthorized, last.error?.code)
  }

  @Test fun senzaControlloStessaDomandaEStessoReinvio() = runBlocking {
    assertEquals(AiAssistError.NotAuthorized, client.ask(page, sendId).single().error?.code)
    assertEquals(AiAssistProtocol.askRequest(page, sendId), asks.single())
    asks.clear()
    loseFirst = true
    val result = client.start(withFile, sendId)
    assertClosed(sends = 2, connections = 3)
    assertFileClosed()
    assertEquals(AiAssistError.NotAuthorized, (result as AiAssistStart.Refused).error.code)
    assertEquals(AiAssistProtocol.askRequest(withFile, sendId, handle!!.uri), asks.first())
    assertEquals(asks.first(), asks.last())
  }

  @Test fun annullareDuranteLaRicercaEvitaLapertura() = runBlocking {
    val job = launch(start = CoroutineStart.LAZY) { client.ask(page).single() }
    onLocate = { job.cancel() }
    job.join()
    assertTrue(job.isCancelled)
    assertClosed(connections = 0)
  }

  @Test fun annullareDuranteLaperturaEvitaLaNegoziazioneEChiudeLaSorgente() = runBlocking {
    val job = launch(start = CoroutineStart.LAZY) { client.start(withFile) }
    onOpen = { job.cancel() }
    job.join()
    assertTrue(job.isCancelled)
    assertEquals(0, negotiations)
    assertClosed()
    assertEquals(null, handle)
    assertEquals(1, sourceCloses)
  }

  @Test fun annullareDuranteLaNegoziazioneFermaAncheAskSenzaControllo() = runBlocking {
    val job = launch(start = CoroutineStart.LAZY) { client.ask(page).single() }
    onNegotiate = { job.cancel() }
    job.join()
    assertTrue(job.isCancelled)
    assertClosed()
  }

  @Test fun annullareNelControlloDiStartEvitaLaChiamata() = runBlocking {
    val job = launch(start = CoroutineStart.LAZY) {
      val running = this
      client.start(withFile, sendId) { running.cancel(); true }
    }
    job.join()
    assertClosed()
    assertTrue(job.isCancelled)
    assertFileClosed()
  }

  @Test fun erroreLocaleSenzaRiprovaInDueLingue() {
    val error = AiAssistError(AiAssistError.Withdrawn)
    assertFalse(error.retryable)
    assertEquals("La pagina è cambiata. Invio interrotto", error.message("it"))
    assertEquals("The page changed. Sending stopped", error.message("en"))
    assertFalse(error.code in AiAssistError.Codes)
  }

  @Test fun firmeDellaR38() {
    val client = AiAssistClient::class.java
    val request = AiAssistRequest::class.java
    val continuation = Continuation::class.java
    assertEquals(Flow::class.java, client.getMethod("ask", request).returnType)
    assertEquals(Flow::class.java, client.getMethod("ask", request, String::class.java).returnType)
    assertEquals(Any::class.java, client.getMethod("start", request, continuation).returnType)
    assertEquals(Any::class.java, client.getMethod("start", request, String::class.java, continuation).returnType)
  }
}

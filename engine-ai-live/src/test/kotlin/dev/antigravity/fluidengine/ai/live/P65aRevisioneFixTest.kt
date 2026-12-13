package dev.antigravity.fluidengine.ai.live

import dev.antigravity.fluidengine.ai.live.testing.FakeLiveAudioIo
import dev.antigravity.fluidengine.ai.live.testing.FakeLiveSocket
import dev.antigravity.fluidengine.ai.live.testing.FakeLiveVoiceProvider
import dev.antigravity.fluidengine.ai.live.testing.GeminiLiveMessages
import dev.antigravity.fluidengine.ai.live.testing.LIVE_TEST_EPOCH
import dev.antigravity.fluidengine.ai.live.testing.LivePcmSamples
import dev.antigravity.fluidengine.ai.live.testing.liveScript
import dev.antigravity.fluidengine.ai.live.testing.liveTestClock
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.orchestrator.AiConfirmationGate
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import java.io.IOException
import java.time.ZoneOffset
import java.util.Collections
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * P-65a, dopo la revisione · Le prove dei rilievi R1–R22 che le 17 prove del revisore (P65aRevisioneTest) non coprono, e
 * una per ciascun sabotaggio della tabella «Prove che passano per il motivo sbagliato» (D, E, F, H, I, J, M, O).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class P65aRevisioneFixTest {
  private fun texts(c: dev.antigravity.fluidengine.ai.live.testing.FakeLiveConnection): List<String> = c.sentJson().mapNotNull { it["clientContent"] as? JsonObject }
    .flatMap { cc -> cc["turns"]!!.jsonArray.map { it.jsonObject["parts"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content } }

  // ── R1: la sessione doppia sulla stessa maniglia ─────────────────────────────────────────────────────────────

  @Test
  fun `goAway e il canale nuovo rifiutato con 1008 ALREADY_EXISTS - si chiude il vecchio e si riprende`() = runTest {
    val h = LiveHarness(this)
    val opened = h.open()
    val first = opened.connection.socket
    first.serverSend(GeminiLiveMessages.goAway(5_000))
    val second = h.transport.next()
    second.socket.serverReceiveJson()
    second.socket.serverClose(1008, "409 ALREADY_EXISTS: session already exists for this resumption handle")
    runCurrent()
    assertTrue("il vecchio resta aperto mentre si riapre", first.closedByClient)
    advanceTimeBy(600)
    val third = h.transport.next()
    third.socket.serverReceiveJson()
    third.socket.serverSend(GeminiLiveMessages.setupComplete())
    runCurrent()
    assertEquals(LiveState.Listening, opened.session.state.value)
    assertEquals(1, h.transport.connections.count { it.socket.closeCode == null })
    assertTrue(h.events.none { it is LiveEvent.Failed })
    opened.session.close()
  }

  @Test
  fun `goAway e il servizio che stacca il vecchio con 1008 ALREADY_EXISTS - nessun Ended(Error)`() = runTest {
    val h = LiveHarness(this)
    val opened = h.open()
    val first = opened.connection.socket
    first.serverSend(GeminiLiveMessages.goAway(5_000))
    val second = h.transport.next()
    second.socket.serverReceiveJson()
    first.serverClose(1008, "ALREADY_EXISTS")
    runCurrent()
    second.socket.serverSend(GeminiLiveMessages.setupComplete())
    runCurrent()
    assertEquals(LiveState.Listening, opened.session.state.value)
    assertEquals(2, h.transport.connections.size)
    assertTrue(h.events.contains(LiveEvent.Warning(LiveWarning.Resumed)))
    opened.session.close()
  }

  /** Un canale che dopo la chiusura del cliente continua a consegnare quello che il servizio manda (come un canale lento). */
  private class LeakySocket : LiveSocket {
    val toClient = Channel<String>(Channel.UNLIMITED)
    val sent = Collections.synchronizedList(mutableListOf<String>())
    override var closeCode: Int? = null
    override var closeReason: String? = null
    override suspend fun receive(): String? = toClient.receiveCatching().getOrNull()
    override suspend fun send(text: String) {
      if (closeCode != null) throw IOException("chiuso")
      sent += text
    }
    override fun close(code: Int, reason: String) {
      if (closeCode == null) closeCode = code
    }
  }

  @Test
  fun `i messaggi di un canale vecchio dopo la ripresa non entrano nella sessione`() = runTest {
    val sockets = Channel<LeakySocket>(Channel.UNLIMITED)
    val h = LiveHarness(this)
    val transport = LiveTransport { _, _ -> LeakySocket().also { sockets.trySend(it) } }
    val options = LiveOptions(transport = transport, dispatcher = h.dispatcher, clock = h.clock)
    val provider = (LiveProviders.availability(ProviderId.GEMINI, false, LiveKey(FAKE_KEY), LiveTariffBook.BUILT_IN, options) as LiveAvailability.Ready).provider
    val audio = h.audio()
    val opening = async { provider.open(h.config(), audio) { LiveToolReply.Refused("") } }
    val first = sockets.receive()
    runCurrent()
    first.toClient.trySend(GeminiLiveMessages.setupComplete())
    first.toClient.trySend(GeminiLiveMessages.resumption("maniglia-1"))
    val session = opening.await()
    val events = Collections.synchronizedList(mutableListOf<LiveEvent>())
    backgroundScope.launch { session.events.collect { events += it } }
    first.toClient.trySend(GeminiLiveMessages.goAway(5_000))
    val second = sockets.receive()
    runCurrent()
    second.toClient.trySend(GeminiLiveMessages.setupComplete())
    runCurrent()
    assertEquals(1000, first.closeCode) // chiuso dal cliente dopo il setupComplete del nuovo
    first.toClient.trySend(GeminiLiveMessages.outputTranscription("VECCHIO"))
    first.toClient.trySend(GeminiLiveMessages.audio(LivePcmSamples.tone(440.0, 100, 24_000)))
    runCurrent()
    assertTrue(events.none { it is LiveEvent.Said })
    assertTrue(audio.played.isEmpty())
    session.close()
  }

  // ── F e M: le chiusure da cui ci si riprende, e la ripresa senza maniglia ───────────────────────────────────

  @Test
  fun `la chiusura per inattivita' (1008) si riprende con la maniglia`() = runTest {
    val h = LiveHarness(this)
    val opened = h.open()
    opened.connection.socket.serverClose(1008, "Session closed due to client inactivity.")
    runCurrent()
    assertEquals(LiveState.Reconnecting(1), opened.session.state.value)
    opened.session.close()
  }

  @Test
  fun `la ripresa senza maniglia rimanda la chat iniziale`() = runTest {
    val h = LiveHarness(this)
    val context = listOf(Message.User("Che tempo fa?"), Message.Assistant("Sole."))
    val opening = async { h.provider().open(h.config(context = context), h.audio()) { LiveToolReply.Refused("") } }
    val first = h.transport.next()
    first.socket.serverReceiveJson()
    first.socket.serverSend(GeminiLiveMessages.setupComplete()) // nessuna maniglia: il servizio non ne ha date
    val session = opening.await()
    runCurrent()
    first.socket.drop()
    advanceTimeBy(600)
    val again = h.transport.next()
    val setup = again.socket.serverReceiveJson()!!["setup"]!!.jsonObject
    assertEquals(JsonObject(emptyMap()), setup["sessionResumption"])
    again.socket.serverSend(GeminiLiveMessages.setupComplete())
    runCurrent()
    assertEquals(listOf("Che tempo fa?", "Sole."), texts(again))
    session.close()
  }

  // ── I e J: i tetti di tempo ─────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `senza setupComplete l'apertura finisce col tetto e chiude il canale`() = runTest {
    val h = LiveHarness(this)
    val audio = h.audio()
    val opening = async { runCatching { h.provider().open(h.config(), audio) { LiveToolReply.Refused("") } } }
    val c = h.transport.next()
    c.socket.serverReceiveJson()
    advanceTimeBy(14_999)
    runCurrent()
    assertFalse("finita prima del tetto", opening.isCompleted)
    advanceTimeBy(2)
    runCurrent()
    // Finita proprio al tetto: non dopo (il tempo virtuale salterebbe a una scadenza infinita).
    assertTrue("non finita al tetto di 15 s", opening.isCompleted)
    val reason = (opening.await().exceptionOrNull() as LiveOpenException).reason as LiveRefusal.Service
    assertTrue(reason.error is AiError.Timeout)
    assertNotNull(c.socket.closeCode)
    assertTrue(audio.closed)
  }

  @Test
  fun `uno strumento che non risponde riceve il tetto e il modello lo sa`() = runTest {
    val h = LiveHarness(this)
    val opened = h.open(tools = { delay(Long.MAX_VALUE); LiveToolReply.Done(ToolOutput("mai")) })
    opened.connection.socket.serverSend(GeminiLiveMessages.toolCall("c1", "lento"))
    runCurrent()
    advanceTimeBy(30_001)
    runCurrent()
    val response = opened.connection.sentJson().mapNotNull { it["toolResponse"] as? JsonObject }.single()["functionResponses"]!!.jsonArray[0].jsonObject
    assertEquals("c1", response["id"]!!.jsonPrimitive.content)
    assertEquals("lo strumento non ha risposto in tempo", response["response"]!!.jsonObject["error"]!!.jsonPrimitive.content)
    opened.session.close()
  }

  // ── H, R20: il token effimero ──────────────────────────────────────────────────────────────────────────────

  @Test
  fun `il token effimero si chiede con uses 1, la chiave nell'intestazione e niente nell'indirizzo`() = runBlocking {
    val server = MockWebServer()
    server.enqueue(MockResponse().setBody("""{"name":"auth_tokens/abc123"}""").setHeader("Content-Type", "application/json"))
    server.start()
    try {
      val minter = GeminiTokenMinter(AiHttp(userAgent = "prova"), server.url("/v1beta/auth_tokens").toString(), clock = { LIVE_TEST_EPOCH })
      assertEquals("auth_tokens/abc123", minter.mint(LiveKey(FAKE_KEY)))
      val request = server.takeRequest()
      assertEquals("/v1beta/auth_tokens", request.path)
      assertEquals(FAKE_KEY, request.getHeader("x-goog-api-key"))
      val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
      assertEquals(1, body["uses"]!!.jsonPrimitive.content.toInt())
      assertEquals("2026-12-12T10:30:00Z", body["expireTime"]!!.jsonPrimitive.content)
      assertEquals("2026-12-12T10:01:00Z", body["newSessionExpireTime"]!!.jsonPrimitive.content)
    } finally {
      server.shutdown()
    }
  }

  @Test
  fun `il token si riusa nelle riprese e non finisce negli errori`() = runTest {
    val h = LiveHarness(this)
    var minted = 0
    h.options.tokens = LiveTokenMinter { minted++; "auth_tokens/segreto-$minted" }
    h.transport.refuse = { _, headers -> if (headers.containsKey("x-goog-api-key")) 403 else null }
    val opening = async { h.provider().open(h.config(), h.audio()) { LiveToolReply.Refused("") } }
    val first = h.transport.next()
    first.socket.serverReceiveJson()
    first.socket.serverSend(GeminiLiveMessages.setupComplete())
    first.socket.serverSend(GeminiLiveMessages.resumption("maniglia-1"))
    val session = opening.await()
    val events = Collections.synchronizedList(mutableListOf<LiveEvent>())
    backgroundScope.launch { session.events.collect { events += it } }
    runCurrent()
    first.socket.drop()
    advanceTimeBy(600)
    val second = h.transport.next()
    second.socket.serverReceiveJson()
    assertEquals(1, minted)
    assertEquals("Token auth_tokens/segreto-1", second.headers["Authorization"])
    second.socket.serverSend(GeminiLiveMessages.setupComplete())
    runCurrent()
    second.socket.serverClose(1007, "bad request for token auth_tokens/segreto-1 (Token auth_tokens/segreto-1)")
    runCurrent()
    val failed = events.filterIsInstance<LiveEvent.Failed>().single()
    assertFalse(failed.error.message.orEmpty().contains("segreto"))
    assertFalse(failed.error.providerMessage.orEmpty().contains("segreto"))
  }

  // ── R7: una cancellazione dopo il tocco ─────────────────────────────────────────────────────────────────────

  @Test
  fun `toolCallCancellation dopo il tocco non annulla l'azione e dice alreadyRan`() = runTest {
    val h = LiveHarness(this)
    val gate = AiConfirmationGate()
    val effects = Collections.synchronizedList(mutableListOf<String>())
    val opened = h.open(tools = {
      LiveTools.awaitingTap(gate, ConfirmationText("Cancello?"), backgroundScope) {
        delay(1_000)
        effects += "fatto"
        ToolOutput("cancellato")
      }
    })
    opened.connection.socket.serverSend(GeminiLiveMessages.toolCall("fc-1", "cancella_promemoria"))
    runCurrent()
    gate.resolve(gate.current.value!!.id, confirmed = true)
    runCurrent()
    opened.connection.socket.serverSend(GeminiLiveMessages.toolCallCancellation("fc-1"))
    runCurrent()
    advanceTimeBy(1_500)
    runCurrent()
    assertEquals(listOf("fatto"), effects)
    assertEquals(listOf(LiveEvent.ToolCancelled("fc-1", alreadyRan = true)), h.events.filterIsInstance<LiveEvent.ToolCancelled>())
    assertTrue(texts(opened.connection).any { "cancellato" in it })
    opened.session.close()
  }

  // ── R6: l'evento per l'app ──────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `lo strumento finito durante la riconnessione arriva all'app come ToolOrphaned e al modello come testo`() = runTest {
    val h = LiveHarness(this)
    val release = CompletableDeferred<Unit>()
    val opened = h.open(tools = { release.await(); LiveToolReply.Done(ToolOutput("promemoria creato")) })
    opened.connection.socket.serverSend(GeminiLiveMessages.toolCall("c1", "crea_promemoria"))
    runCurrent()
    opened.connection.socket.drop()
    runCurrent()
    release.complete(Unit)
    runCurrent()
    advanceTimeBy(600)
    val again = h.transport.next()
    again.socket.serverReceiveJson()
    again.socket.serverSend(GeminiLiveMessages.setupComplete())
    runCurrent()
    assertTrue(h.events.contains(LiveEvent.ToolOrphaned("c1", "crea_promemoria")))
    val said = texts(again).single()
    assertTrue(said, "c1" in said && "non rifarlo" in said && "promemoria creato" in said)
    assertTrue(again.sentJson().none { it["toolResponse"] != null })
    opened.session.close()
  }

  // ── R10: la chat iniziale coi modelli 3.8 ─────────────────────────────────────────────────────────────────────

  @Test
  fun `coi modelli 3_8 la chat iniziale porta historyConfig e chiude il turno, col 4 no`() = runTest {
    val h = LiveHarness(this)
    val context = listOf(Message.User("Ciao"), Message.Assistant("Ciao!"))
    for ((model, history) in listOf("gemini-3.8-live" to true, "gemini-4-live" to false)) {
      val opened = h.open(h.config(models = listOf(model), context = context))
      val setup = opened.setup["setup"]!!.jsonObject
      assertEquals(model, history, setup["historyConfig"]?.jsonObject?.get("initialHistoryInClientContent")?.jsonPrimitive?.content == "true")
      val client = opened.connection.sentJson().mapNotNull { it["clientContent"] as? JsonObject }.single()
      assertEquals(model, history.toString(), client["turnComplete"]!!.jsonPrimitive.content)
      opened.session.close()
    }
  }

  // ── R17: i consumi non scendono ───────────────────────────────────────────────────────────────────────────────

  @Test
  fun `al primo usageMetadata la stima di prima resta e il delta del costo non e' mai negativo`() = runTest {
    val h = LiveHarness(this)
    val audio = h.audio()
    val opened = h.open(audio = audio)
    val s = opened.connection.socket
    repeat(20) { s.serverSend(GeminiLiveMessages.audio(LivePcmSamples.tone(440.0, 100, 24_000))) } // 2 s: 600 micro$
    s.serverSend(GeminiLiveMessages.turnComplete())
    runCurrent()
    s.serverSend(GeminiLiveMessages.usage(audioIn = 10, audioOut = 10)) // pochi token: costo da token minimo
    runCurrent()
    val usage = h.events.filterIsInstance<LiveEvent.Usage>()
    assertEquals(LiveCertainty.ESTIMATED, usage.first().total.certainty)
    assertEquals(LiveCertainty.REPORTED, usage.last().total.certainty)
    assertTrue(usage.all { (it.delta.cost ?: 0) >= 0 })
    assertTrue(usage.last().total.cost!! >= usage.first().total.cost!!)
    opened.session.close()
  }

  // ── D, E, R19: la soglia del listino ──────────────────────────────────────────────────────────────────────────

  @Test
  fun `il prezzo vale 120 giorni contando il giorno della lettura, nel fuso indicato`() {
    val book = LiveTariffBook.BUILT_IN // letto il 2026-12-12
    val day = 86_400_000L
    val noonUtc = LIVE_TEST_EPOCH + 2 * 3_600_000L
    assertNotNull(book.valid("gemini-4-live", noonUtc + 119 * day, ZoneOffset.UTC)) // 10/4/2027, il 120° giorno
    assertNull(book.valid("gemini-4-live", noonUtc + 120 * day, ZoneOffset.UTC)) // 11/4/2027
    // Alle 23:30 UTC del 120° giorno in Italia e' gia' il giorno dopo.
    val lateUtc = LIVE_TEST_EPOCH + 119 * day + 13 * 3_600_000L + 30 * 60_000L
    assertNotNull(book.valid("gemini-4-live", lateUtc, ZoneOffset.UTC))
    assertNull(book.valid("gemini-4-live", lateUtc, java.time.ZoneId.of("Europe/Rome")))
  }

  @Test
  fun `una data di lettura nel futuro (orologio indietro) non vale`() {
    val day = 86_400_000L
    assertNotNull(LiveTariffBook.BUILT_IN.valid("gemini-4-live", LIVE_TEST_EPOCH - day, ZoneOffset.UTC)) // un giorno di tolleranza
    assertNull(LiveTariffBook.BUILT_IN.valid("gemini-4-live", LIVE_TEST_EPOCH - 3 * day, ZoneOffset.UTC))
  }

  @Test
  fun `un listino remoto con un prezzo oltre il tetto e' rifiutato`() {
    val json = """{"tariffs":[{"model":"gemini-4-live","currency":"USD","audioInPerMinute":5000,"audioOutPerMinute":18000,
      "audioInPerMillion":3000000,"audioOutPerMillion":12000000,"textInPerMillion":2000000000,"textOutPerMillion":4500000,
      "verifiedOn":"2026-12-12","source":"https://aistudio.google.com/docs/pricing"}]}"""
    assertNull(LiveTariffBook.parse(json))
  }

  // ── R11: il servizio finto non fa mai rete vera ───────────────────────────────────────────────────────────────

  @Test
  fun `il finto col rifiuto dell'intestazione usa il token finto, e col cancello chiuso non apre`() = runTest {
    val script = liveScript { pause(1) }
    val provider = FakeLiveVoiceProvider(script, testScheduler)
    provider.transport.refuse = { _, headers -> if (headers.containsKey("x-goog-api-key")) 401 else null }
    val audio = FakeLiveAudioIo(clock = liveTestClock(testScheduler))
    val session = provider.open(LiveSessionConfig(models = listOf("gemini-4-live"), systemInstruction = "x"), audio) { LiveToolReply.Refused("") }
    assertEquals("Token auth_tokens/finto", provider.transport.connections.single().headers["Authorization"])
    session.close()

    val closed = FakeLiveVoiceProvider(liveScript { }, testScheduler, freeOnly = true, service = ProviderId.OPENROUTER)
    assertEquals(LiveAvailability.Closed(LiveRefusal.FreeOnly(ProviderId.OPENROUTER)), closed.availability)
    try {
      closed.open(LiveSessionConfig(models = listOf("gemini-4-live"), systemInstruction = "x"), FakeLiveAudioIo(clock = liveTestClock(testScheduler))) { LiveToolReply.Refused("") }
      fail("il cancello doveva restare chiuso")
    } catch (e: LiveOpenException) {
      assertEquals(LiveRefusal.FreeOnly(ProviderId.OPENROUTER), e.reason)
    }
  }

  // ── Ricontrollo (F1, F2, M5) ──────────────────────────────────────────────────────────────────────────────────

  /** Un canale finto che puo' trattenere una send specifica (per riprodurre una caduta o una pausa nel mezzo). */
  private class PausingSocket(
    val inner: FakeLiveSocket = FakeLiveSocket(),
    private val holdWhen: (String) -> Boolean = { false },
  ) : LiveSocket by inner {
    val held = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    private var alreadyHeld = false

    override suspend fun send(text: String) {
      if (!alreadyHeld && holdWhen(text)) {
        alreadyHeld = true
        held.complete(Unit)
        release.await()
      }
      inner.send(text)
    }
  }

  @Test
  fun `F1 - dopo goAway, se il canale nuovo cade mentre svuota la coda del microfono la sessione riparte`() = runTest {
    val sockets = Collections.synchronizedList(mutableListOf<PausingSocket>())
    val arrivals = Channel<PausingSocket>(Channel.UNLIMITED)
    val h = LiveHarness(this)
    val transport = LiveTransport { _, _ ->
      val index = sockets.size
      // La chiave JSON "realtimeInput": distingue i fotogrammi del microfono da "realtimeInputConfig" del setup.
      val s = PausingSocket(holdWhen = { index == 1 && "\"realtimeInput\":" in it })
      sockets += s
      arrivals.trySend(s)
      s
    }
    val options = LiveOptions(transport = transport, dispatcher = h.dispatcher, clock = h.clock)
    val provider = (LiveProviders.availability(ProviderId.GEMINI, false, LiveKey(FAKE_KEY), LiveTariffBook.BUILT_IN, options) as LiveAvailability.Ready).provider
    val audio = h.audio()
    val opening = async { provider.open(h.config(), audio) { LiveToolReply.Refused("") } }
    val first = arrivals.receive()
    first.inner.serverReceiveJson()
    first.inner.serverSend(GeminiLiveMessages.setupComplete())
    first.inner.serverSend(GeminiLiveMessages.resumption("maniglia-1"))
    val session = opening.await()
    runCurrent()

    // Parte goAway, nel frattempo arriva un fotogramma del microfono che va in pendingMic.
    first.inner.serverSend(GeminiLiveMessages.goAway(5_000))
    runCurrent()
    audio.push(PcmFrame(LivePcmSamples.tone(440.0, 20, 16_000), 16_000))
    runCurrent()

    val second = arrivals.receive()
    second.inner.serverReceiveJson()
    second.inner.serverSend(GeminiLiveMessages.setupComplete())
    runCurrent()
    assertTrue("la scrittura del microfono in coda doveva sospendersi", second.held.isCompleted)

    // Il canale nuovo cade proprio mentre finishResume sta svuotando pendingMic.
    second.inner.drop()
    runCurrent()
    second.release.complete(Unit)
    runCurrent()

    // La sessione non deve restare bloccata in Listening senza canale: deve ripartire sul terzo canale.
    advanceTimeBy(600)
    runCurrent()
    assertEquals("attesa una terza apertura dopo la caduta del secondo canale (stato=${session.state.value})", 3, sockets.size)
    val third = arrivals.receive()
    third.inner.serverReceiveJson()
    third.inner.serverSend(GeminiLiveMessages.setupComplete())
    runCurrent()
    assertEquals(LiveState.Listening, session.state.value)
    assertEquals(1, sockets.count { it.closeCode == null })
    session.close()
  }

  @Test
  fun `F1 - se si mette in pausa mentre finishResume manda la chat iniziale, il canale nuovo si chiude`() = runTest {
    val sockets = Collections.synchronizedList(mutableListOf<PausingSocket>())
    val arrivals = Channel<PausingSocket>(Channel.UNLIMITED)
    val h = LiveHarness(this)
    val transport = LiveTransport { _, _ ->
      val index = sockets.size
      val s = PausingSocket(holdWhen = { index == 1 && "clientContent" in it })
      sockets += s
      arrivals.trySend(s)
      s
    }
    val options = LiveOptions(transport = transport, dispatcher = h.dispatcher, clock = h.clock)
    val provider = (LiveProviders.availability(ProviderId.GEMINI, false, LiveKey(FAKE_KEY), LiveTariffBook.BUILT_IN, options) as LiveAvailability.Ready).provider
    val context = listOf(Message.User("Ciao"), Message.Assistant("Ciao!"))
    val opening = async { provider.open(h.config(context = context), h.audio()) { LiveToolReply.Refused("") } }
    val first = arrivals.receive()
    first.inner.serverReceiveJson()
    first.inner.serverSend(GeminiLiveMessages.setupComplete()) // nessuna maniglia: alla ripresa rimanda la chat iniziale
    val session = opening.await()
    runCurrent()

    first.inner.drop()
    advanceTimeBy(600)
    val second = arrivals.receive()
    second.inner.serverReceiveJson()
    second.inner.serverSend(GeminiLiveMessages.setupComplete())
    runCurrent()
    assertTrue("sendInitialContext doveva sospendersi", second.held.isCompleted)

    session.pause(LivePause.App)
    runCurrent()
    assertEquals(LiveState.Paused(LivePause.App), session.state.value)
    assertNotNull("il canale nuovo e' rimasto aperto dopo la pausa", second.closeCode)
    assertEquals(0, sockets.count { it.closeCode == null })
    session.close()
  }

  @Test
  fun `F2 - lo strumento orfano che finisce dopo la ripresa manda subito il testo al modello`() = runTest {
    val h = LiveHarness(this)
    val release = CompletableDeferred<Unit>()
    val opened = h.open(tools = { release.await(); LiveToolReply.Done(ToolOutput("promemoria salvato")) })
    opened.connection.socket.serverSend(GeminiLiveMessages.toolCall("c1", "crea_promemoria"))
    runCurrent()
    assertEquals(LiveState.UsingTools(listOf("crea_promemoria")), opened.session.state.value)

    // Cade e si riprende mentre lo strumento e' ancora in corso (diventa orfano in recoverTools).
    opened.connection.socket.drop()
    runCurrent()
    advanceTimeBy(600)
    val again = h.transport.next()
    again.socket.serverReceiveJson()
    again.socket.serverSend(GeminiLiveMessages.setupComplete())
    runCurrent()
    assertEquals(LiveState.UsingTools(listOf("crea_promemoria")), opened.session.state.value)

    // Lo strumento finisce adesso, a sessione gia' ripresa.
    release.complete(Unit)
    runCurrent()
    assertTrue(h.events.contains(LiveEvent.ToolOrphaned("c1", "crea_promemoria")))
    val sent = texts(again)
    assertEquals("il risultato dello strumento orfano non e' stato spedito al modello", 1, sent.size)
    assertTrue(sent.single(), "c1" in sent.single() && "non rifarlo" in sent.single() && "promemoria salvato" in sent.single())
    assertTrue(again.sentJson().none { it["toolResponse"] != null })
    assertEquals(LiveState.Thinking, opened.session.state.value)

    again.socket.serverSend(GeminiLiveMessages.turnComplete())
    runCurrent()
    assertEquals(LiveState.Listening, opened.session.state.value)
    opened.session.close()
  }

  @Test
  fun `F2 - lo strumento orfano che finisce rifiutato dopo la ripresa torna in Listening`() = runTest {
    val h = LiveHarness(this)
    val release = CompletableDeferred<Unit>()
    val opened = h.open(tools = { release.await(); LiveToolReply.Refused("annullato") })
    opened.connection.socket.serverSend(GeminiLiveMessages.toolCall("c1", "crea_promemoria"))
    runCurrent()
    opened.connection.socket.drop()
    runCurrent()
    advanceTimeBy(600)
    val again = h.transport.next()
    again.socket.serverReceiveJson()
    again.socket.serverSend(GeminiLiveMessages.setupComplete())
    runCurrent()

    release.complete(Unit)
    runCurrent()
    assertTrue(texts(again).isEmpty())
    assertTrue(again.sentJson().none { it["toolResponse"] != null })
    assertEquals(LiveState.Listening, opened.session.state.value)
    opened.session.close()
  }

  @Test
  fun `M5 - la ripresa non ricontrolla la scadenza del listino accettato all'apertura`() = runTest {
    var now = LIVE_TEST_EPOCH
    val h = LiveHarness(this)
    val options = LiveOptions(transport = h.transport, dispatcher = h.dispatcher, clock = { now }, log = { h.logs += it })
    val provider = (LiveProviders.availability(ProviderId.GEMINI, false, LiveKey(FAKE_KEY), LiveTariffBook.BUILT_IN, options) as LiveAvailability.Ready).provider
    val opening = async { provider.open(h.config(), h.audio()) { LiveToolReply.Refused("") } }
    val first = h.transport.next()
    first.socket.serverReceiveJson()
    first.socket.serverSend(GeminiLiveMessages.setupComplete())
    first.socket.serverSend(GeminiLiveMessages.resumption("maniglia-1"))
    val session = opening.await()
    val events = Collections.synchronizedList(mutableListOf<LiveEvent>())
    backgroundScope.launch { session.events.collect { events += it } }
    runCurrent()

    // Oltre i 120 giorni di validita' del listino di serie: una nuova apertura fallirebbe, la ripresa no.
    now += 130L * 86_400_000L
    assertNull(LiveTariffBook.BUILT_IN.valid("gemini-4-live", now))

    first.socket.drop()
    advanceTimeBy(600)
    val again = h.transport.next()
    again.socket.serverReceiveJson()
    again.socket.serverSend(GeminiLiveMessages.setupComplete())
    runCurrent()
    assertEquals(LiveState.Listening, session.state.value)
    assertTrue(events.contains(LiveEvent.Warning(LiveWarning.Resumed)))
    assertTrue(events.none { it is LiveEvent.Failed })
    session.close()
  }
}

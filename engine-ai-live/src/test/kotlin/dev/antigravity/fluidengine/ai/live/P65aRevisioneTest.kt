package dev.antigravity.fluidengine.ai.live

import dev.antigravity.fluidengine.ai.live.testing.GeminiLiveMessages
import dev.antigravity.fluidengine.ai.live.testing.LIVE_TEST_EPOCH
import dev.antigravity.fluidengine.ai.live.testing.LivePcmSamples
import dev.antigravity.fluidengine.ai.orchestrator.AiConfirmationGate
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import java.util.Collections
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * REVISIONE P-65a (prove temporanee del revisore). Ogni prova afferma il comportamento GIUSTO: se fallisce, il difetto c'e'.
 * Il numero REVnn rimanda al rapporto (RAPPORTO.md nella radice della copia di revisione).
 */
class P65aRevisioneTest {

  // ── R1: goAway e il canale vecchio che cade prima del setupComplete del nuovo ────────────────────────────────────
  @Test
  fun `REV01a goAway poi il vecchio canale cade - resta una sola connessione viva`() = runTest {
    val h = LiveHarness(this)
    val opened = h.open()
    val first = opened.connection.socket
    first.serverSend(GeminiLiveMessages.goAway(1_000))
    runCurrent()
    val second = h.transport.next()
    second.socket.serverReceiveJson()
    first.drop() // il servizio chiude il vecchio (timeLeft scaduto) prima che il nuovo dica setupComplete
    runCurrent()
    advanceTimeBy(600)
    runCurrent()
    second.socket.serverSend(GeminiLiveMessages.setupComplete())
    runCurrent()
    // anche la riconnessione partita dalla caduta riceve il suo setupComplete
    h.transport.connections.drop(2).forEach { c -> c.socket.serverReceiveJson(); c.socket.serverSend(GeminiLiveMessages.setupComplete()) }
    runCurrent()
    val alive = h.transport.connections.filter { it.socket.closeCode == null }
    assertEquals("aperture=${h.transport.connections.size}, vive=${alive.size}", 1, alive.size)
    opened.session.close()
    runCurrent()
    assertTrue("dopo close resta un canale aperto", h.transport.connections.all { it.socket.closeCode != null })
  }

  @Test
  fun `REV01b goAway poi il vecchio canale cade - la sessione ripresa non finisce per Network`() = runTest {
    val h = LiveHarness(this)
    val opened = h.open()
    val first = opened.connection.socket
    first.serverSend(GeminiLiveMessages.goAway(1_000))
    runCurrent()
    val second = h.transport.next()
    second.socket.serverReceiveJson()
    first.drop()
    runCurrent()
    advanceTimeBy(600)
    runCurrent()
    second.socket.serverSend(GeminiLiveMessages.setupComplete())
    runCurrent()
    advanceTimeBy(70_000) // le aperture della riconnessione non ricevono mai setupComplete
    runCurrent()
    assertEquals(
      "stato=${opened.session.state.value}, aperture=${h.transport.connections.size}",
      false, opened.session.state.value is LiveState.Ended,
    )
    opened.session.close()
  }

  // ── R2: pause() durante una riconnessione ─────────────────────────────────────────────────────────────────────
  @Test
  fun `REV02 pause durante Reconnecting resta in pausa e non lascia canali aperti`() = runTest {
    val h = LiveHarness(this)
    val opened = h.open()
    opened.connection.socket.drop()
    runCurrent()
    assertTrue(opened.session.state.value is LiveState.Reconnecting)
    opened.session.pause(LivePause.Call)
    runCurrent()
    advanceTimeBy(600)
    runCurrent()
    h.transport.connections.drop(1).forEach { c -> c.socket.serverReceiveJson(); c.socket.serverSend(GeminiLiveMessages.setupComplete()) }
    runCurrent()
    val alive = h.transport.connections.count { it.socket.closeCode == null }
    assertEquals(
      "stato=${opened.session.state.value}, canali aperti in pausa=$alive",
      LiveState.Paused(LivePause.Call) to 0, opened.session.state.value to alive,
    )
    opened.session.close()
  }

  // ── R3: cancellazione dell'apertura e close() durante la riconnessione ────────────────────────────────────────
  @Test
  fun `REV03a annullare open mentre aspetta setupComplete chiude il canale`() = runTest {
    val h = LiveHarness(this)
    val audio = h.audio()
    val opening = async { h.provider().open(h.config(), audio) { LiveToolReply.Refused("") } }
    val c = h.transport.next()
    c.socket.serverReceiveJson()
    runCurrent()
    opening.cancel()
    runCurrent()
    assertTrue("audio chiuso", audio.closed)
    assertNotNull("il canale aperto per il setup resta aperto (closeCode null)", c.socket.closeCode)
  }

  @Test
  fun `REV03b close durante la riconnessione chiude anche il canale in apertura`() = runTest {
    val h = LiveHarness(this)
    val opened = h.open()
    opened.connection.socket.drop()
    runCurrent()
    advanceTimeBy(600)
    runCurrent()
    val again = h.transport.connections[1]
    again.socket.serverReceiveJson()
    opened.session.close()
    runCurrent()
    assertNotNull("il canale della riconnessione resta aperto dopo close()", again.socket.closeCode)
  }

  // ── R4: la trascrizione di chi parla arriva dopo il primo audio di Aria ───────────────────────────────────────
  @Test
  fun `REV04 inputTranscription dopo l'inizio della risposta non spezza il turno della persona`() = runTest {
    val h = LiveHarness(this)
    val opened = h.open()
    val s = opened.connection.socket
    s.serverSend(GeminiLiveMessages.inputTranscription("Che ore"))
    s.serverSend(GeminiLiveMessages.audio(LivePcmSamples.tone(440.0, 100, 24_000)))
    s.serverSend(GeminiLiveMessages.inputTranscription(" sono?")) // «no guaranteed ordering» (riferimento)
    s.serverSend(GeminiLiveMessages.outputTranscription("Sono le dieci"))
    s.serverSend(GeminiLiveMessages.turnComplete())
    runCurrent()
    advanceTimeBy(200)
    val turns = opened.session.close().turns.map { it.who to it.text }
    assertEquals(listOf(LiveWho.User to "Che ore sono?", LiveWho.Assistant to "Sono le dieci"), turns)
  }

  // ── R5: uno strumento che finisce durante la riconnessione ───────────────────────────────────────────────────
  @Test
  fun `REV05 la risposta di uno strumento finito durante la riconnessione non si perde in silenzio`() = runTest {
    val h = LiveHarness(this)
    val release = CompletableDeferred<Unit>()
    val ran = Collections.synchronizedList(mutableListOf<String>())
    val opened = h.open(tools = { call -> release.await(); ran += call.callId; LiveToolReply.Done(ToolOutput("fatto")) })
    opened.connection.socket.serverSend(GeminiLiveMessages.toolCall("c1", "salva_nota"))
    runCurrent()
    opened.connection.socket.drop()
    runCurrent()
    release.complete(Unit)
    runCurrent()
    advanceTimeBy(600)
    runCurrent()
    val again = h.transport.connections[1]
    again.socket.serverReceiveJson()
    again.socket.serverSend(GeminiLiveMessages.setupComplete())
    runCurrent()
    val responded = h.transport.connections.flatMap { it.sentJson() }.any { m ->
      ((m["toolResponse"] as? JsonObject)?.get("functionResponses")?.jsonArray.orEmpty()).any { it.jsonObject["id"]?.jsonPrimitive?.content == "c1" } ||
        (m["clientContent"] as? JsonObject)?.toString()?.contains("c1") == true
    }
    assertEquals(listOf("c1"), ran)
    assertTrue("lo strumento ha girato ma ne' il modello ne' un evento lo sanno; eventi=${h.events}", responded)
    opened.session.close()
  }

  @Test
  fun `REV05b dopo la ripresa con uno strumento finito lo stato non resta UsingTools`() = runTest {
    val h = LiveHarness(this)
    val release = CompletableDeferred<Unit>()
    val opened = h.open(tools = { release.await(); LiveToolReply.Done(ToolOutput("fatto")) })
    opened.connection.socket.serverSend(GeminiLiveMessages.toolCall("c1", "salva_nota"))
    runCurrent()
    opened.connection.socket.drop()
    runCurrent()
    release.complete(Unit)
    runCurrent()
    advanceTimeBy(600)
    runCurrent()
    val again = h.transport.connections[1]
    again.socket.serverReceiveJson()
    again.socket.serverSend(GeminiLiveMessages.setupComplete())
    runCurrent()
    val afterResume = opened.session.state.value
    again.socket.serverSend(GeminiLiveMessages.outputTranscription("Eccomi"))
    again.socket.serverSend(GeminiLiveMessages.audio(LivePcmSamples.tone(440.0, 100, 24_000)))
    runCurrent()
    val whileSpeaking = opened.session.state.value
    again.socket.serverSend(GeminiLiveMessages.turnComplete())
    advanceTimeBy(200)
    runCurrent()
    val afterTurn = opened.session.state.value
    assertEquals(
      "dopo la ripresa=$afterResume, mentre parla=$whileSpeaking, a turno chiuso=$afterTurn",
      LiveState.Speaking to LiveState.Listening, whileSpeaking to afterTurn,
    )
    opened.session.close()
  }

  // ── R6: la riserva dei modelli ────────────────────────────────────────────────────────────────────────────────
  @Test
  fun `REV06a un 1007 che nomina il modello non fa passare alla riserva`() = runTest {
    val h = LiveHarness(this)
    val opening = async { runCatching { h.provider().open(h.config(), h.audio()) { LiveToolReply.Refused("") } } }
    val first = h.transport.next()
    first.socket.serverReceiveJson()
    first.socket.serverClose(1007, "Request contains an invalid argument: wordTimestamp is not supported by this model.")
    runCurrent()
    val count = h.transport.connections.size
    opening.cancel()
    assertEquals("aperture dopo un 1007 (richiesta non valida)", 1, count)
  }

  @Test
  fun `REV06b un 404 HTTP all'apertura (prima del setup) non e' modello inesistente`() = runTest {
    val h = LiveHarness(this)
    var refused = 0
    h.transport.refuse = { _, _ -> refused++; 404 }
    val result = runCatching { h.provider().open(h.config(), h.audio()) { LiveToolReply.Refused("") } }
    assertTrue(result.isFailure)
    assertEquals("aperture tentate con un 404 dell'indirizzo (il modello non e' ancora stato mandato)", 1, refused)
  }

  // ── R7: il listino ────────────────────────────────────────────────────────────────────────────────────────────
  private fun remote(model: String, verifiedOn: String, maxAge: Int = 120) =
    """{"maxAgeDays":$maxAge,"tariffs":[{"model":"$model","currency":"USD","audioInPerMinute":5000,
      "audioOutPerMinute":18000,"audioInPerMillion":3000000,"audioOutPerMillion":12000000,"textInPerMillion":750000,
      "textOutPerMillion":4500000,"verifiedOn":"$verifiedOn","source":"https://aistudio.google.com/docs/pricing"}]}"""

  @Test
  fun `REV07a un listino remoto piu' vecchio non oscura la copia di serie ancora valida`() {
    val book = LiveTariffBook.resolve(remote("gemini-4-live", "2026-01-10"))
    assertNotNull("il remoto scaduto toglie il prezzo valido di serie", book.valid("gemini-4-live", LIVE_TEST_EPOCH))
  }

  @Test
  fun `REV07b il maxAgeDays del remoto non allunga la validita' della copia di serie`() {
    val book = LiveTariffBook.resolve(remote("gemini-3.8-live", "2026-12-12", maxAge = 366))
    val inNovember2027 = LIVE_TEST_EPOCH + 350L * 86_400_000L
    assertNull("la copia di serie di gemini-4-live vale 350 giorni", book.valid("gemini-4-live", inNovember2027))
  }

  @Test
  fun `REV07c un prezzo enorme ma accettato dal listino non fa traboccare il costo`() {
    val t = LiveTariffBook.BUILT_IN.tariffs.first().copy(textInPerMillion = 900_000_000_000L)
    val cost = LiveCosts.cost(t, LiveUsage(textInTokens = 20_000_000L, certainty = LiveCertainty.REPORTED))
    assertTrue("costo=$cost", cost > 0)
  }

  // ── R8: la conferma col tocco che arriva poco prima del tetto ────────────────────────────────────────────────
  @Test
  fun `REV08 un tocco arrivato in tempo con l'azione lenta non diventa «non fatto»`() = runTest {
    val h = LiveHarness(this)
    val gate = AiConfirmationGate()
    val sideEffects = Collections.synchronizedList(mutableListOf<String>())
    val opened = h.open(h.config(), tools = {
      LiveTools.awaitingTap(gate, ConfirmationText("Cancello?"), backgroundScope) {
        sideEffects += "cancellato"
        delay(2_000)
        ToolOutput("cancellato il promemoria")
      }
    })
    opened.connection.socket.serverSend(GeminiLiveMessages.toolCall("fc-1", "cancella_promemoria"))
    runCurrent()
    advanceTimeBy(59_000)
    runCurrent()
    gate.resolve(gate.current.value!!.id, confirmed = true)
    runCurrent()
    advanceTimeBy(3_000)
    runCurrent()
    val texts = opened.connection.sentJson().mapNotNull { it["clientContent"] as? JsonObject }
      .map { it["turns"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content }
    assertEquals(listOf("cancellato"), sideEffects)
    assertFalse("il modello sente: $texts", texts.any { "non fatto" in it })
    opened.session.close()
  }

  // ── R9: il client WebSocket contro un server scritto a mano ──────────────────────────────────────────────────
  private class RawServer(private val afterHandshake: (Socket) -> Unit) : AutoCloseable {
    val server = ServerSocket().apply { receiveBufferSize = 4096; bind(java.net.InetSocketAddress(InetAddress.getLoopbackAddress(), 0)) }
    val port: Int get() = server.localPort
    @Volatile var accepted: Socket? = null
    private val thread = Thread {
      runCatching {
        val s = server.accept()
        accepted = s
        s.receiveBufferSize = 4096
        val input = s.getInputStream()
        var key = ""
        while (true) {
          val line = readLine(input)
          if (line.isEmpty()) break
          if (line.lowercase().startsWith("sec-websocket-key:")) key = line.substringAfter(':').trim()
        }
        val accept = Base64.getEncoder().encodeToString(
          MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray()),
        )
        s.getOutputStream().write("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: $accept\r\n\r\n".toByteArray())
        s.getOutputStream().flush()
        afterHandshake(s)
      }
    }.apply { isDaemon = true; start() }

    private fun readLine(input: InputStream): String {
      val sb = StringBuilder()
      while (true) {
        val c = input.read()
        if (c < 0 || c == '\n'.code) break
        if (c != '\r'.code) sb.append(c.toChar())
      }
      return sb.toString()
    }

    override fun close() {
      runCatching { accepted?.close() }
      runCatching { server.close() }
    }
  }

  private fun frame(op: Int, payload: ByteArray, fin: Boolean = true, rsv: Int = 0, mask: Boolean = false): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    out.write((if (fin) 0x80 else 0) or (rsv shl 4) or op)
    val m = if (mask) 0x80 else 0
    when {
      payload.size < 126 -> out.write(m or payload.size)
      else -> { out.write(m or 126); out.write(payload.size ushr 8); out.write(payload.size and 0xFF) }
    }
    if (mask) {
      val k = byteArrayOf(1, 2, 3, 4)
      out.write(k)
      out.write(ByteArray(payload.size) { (payload[it].toInt() xor k[it % 4].toInt()).toByte() })
    } else {
      out.write(payload)
    }
    return out.toByteArray()
  }

  @Test
  fun `REV09a il client rifiuta i frame che violano la RFC 6455`() = runBlocking {
    val server = RawServer { s ->
      val o = s.getOutputStream()
      o.write(frame(0x1, "rsv1".toByteArray(), rsv = 4)) // RSV1 senza estensione negoziata: 1002
      o.write(frame(0x1, "mascherato".toByteArray(), mask = true)) // frame del server mascherato: 1002
      o.write(frame(0x1, byteArrayOf(0xC3.toByte(), 0x28))) // UTF-8 non valido: 1007
      o.write(frame(0x1, "inizio-".toByteArray(), fin = false))
      o.write(frame(0x1, "nuovo-messaggio-a-meta".toByteArray())) // un TEXT nuovo a meta' di un frammentato: 1002
      o.write(frame(0x9, ByteArray(200))) // ping con piu' di 125 byte: 1002
      o.flush()
      Thread.sleep(3_000)
    }
    server.use {
      val socket = LiveTransport.Default.connect("ws://127.0.0.1:${server.port}/", emptyMap())
      val got = mutableListOf<String>()
      withTimeoutOrNull(2_000) {
        while (true) got += (socket.receive() ?: break)
      }
      socket.close()
      assertEquals("messaggi accettati: $got, closeCode=${socket.closeCode}", emptyList<String>(), got)
    }
  }

  @Test
  fun `REV09b close() libera il canale anche se la scrittura e' bloccata da un server che non legge`() = runBlocking {
    val server = RawServer { Thread.sleep(30_000) } // non legge mai
    server.use {
      val socket = LiveTransport.Default.connect("ws://127.0.0.1:${server.port}/", emptyMap())
      val big = "x".repeat(60_000)
      val writer = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { runCatching { repeat(2_000) { socket.send(big) } } }
      delay(1_500) // le scritture si bloccano quando i buffer sono pieni
      socket.close(1000, "fine")
      val released = withTimeoutOrNull(6_000) { socket.receive(); true }
      writer.cancel()
      assertNotNull("6 s dopo close() il canale non e' ancora chiuso (receive() non torna)", released)
    }
  }

  @Test
  fun `REV09c il trasporto pubblico rifiuta ws in chiaro (le intestazioni portano la chiave)`() {
    val result = runCatching { runBlocking { LiveTransport.Default.connect("ws://127.0.0.1:1/", mapOf("x-goog-api-key" to FAKE_KEY)) } }
    assertTrue("ws:// passa il controllo dello schema: ${result.exceptionOrNull()}", result.exceptionOrNull() is IllegalArgumentException)
  }
}

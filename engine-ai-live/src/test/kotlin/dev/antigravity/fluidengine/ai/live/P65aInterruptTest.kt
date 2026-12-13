package dev.antigravity.fluidengine.ai.live

import dev.antigravity.fluidengine.ai.live.testing.FakeLiveSocket
import dev.antigravity.fluidengine.ai.live.testing.GeminiLiveMessages
import dev.antigravity.fluidengine.ai.live.testing.LivePcmSamples
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** P-65a § 9.1 prova 3: l'interruzione svuota subito l'altoparlante e taglia la trascrizione a quello che si e' sentito. */
class P65aInterruptTest {
  private val sentence = "Allora ti dicevo che domani piove forte"

  /** Aria dice [sentence]: la trascrizione e 2 s di audio in pezzi da 100 ms, mandati subito come fa il servizio. */
  private fun speak(socket: FakeLiveSocket, timed: Boolean) {
    if (timed) {
      // Una parola ogni 250 ms, coi tempi del servizio (startOffset/endOffset).
      sentence.split(' ').forEachIndexed { i, w ->
        socket.serverSend(GeminiLiveMessages.outputTranscription((if (i == 0) "" else " ") + w, i * 250L, (i + 1) * 250L))
      }
    } else {
      socket.serverSend(GeminiLiveMessages.outputTranscription(sentence))
    }
    repeat(20) { socket.serverSend(GeminiLiveMessages.audio(LivePcmSamples.tone(440.0, 100, 24_000, 0.3))) }
  }

  @Test
  fun `interrupted svuota la coda nello stesso giro, torna in ascolto e taglia in proporzione ai ms suonati`() = runTest {
    val h = LiveHarness(this)
    val audio = h.audio()
    val opened = h.open(audio = audio)
    val socket = opened.connection.socket
    speak(socket, timed = false)
    runCurrent()
    assertEquals(LiveState.Speaking, opened.session.state.value)
    assertEquals(2_000L, audio.enqueued)

    advanceTimeBy(600) // 600 ms suonati
    // L'interruzione e subito dopo il primo audio della risposta nuova, nello stesso giro di lettura.
    socket.serverSend(GeminiLiveMessages.interrupted())
    socket.serverSend(GeminiLiveMessages.audio(LivePcmSamples.tone(440.0, 100, 24_000, 0.3)))
    val before = audio.ops.size
    runCurrent()

    assertEquals(listOf("flush", "play"), audio.ops.drop(before)) // svuotata prima di suonare il resto
    assertEquals(listOf(h.clock()), audio.flushes) // e nello stesso istante in cui il messaggio e' arrivato
    val interrupted = h.events.filterIsInstance<LiveEvent.Interrupted>().single()
    assertEquals("a1", interrupted.turnId)
    assertEquals(600L, interrupted.playedMillis)
    assertFalse(interrupted.exact)
    assertEquals("Allora ti", interrupted.heardText) // 30 % dei caratteri, arrotondato alla parola prima
    opened.session.close()
  }

  @Test
  fun `dopo interrupted lo stato torna Listening`() = runTest {
    val h = LiveHarness(this)
    val opened = h.open()
    val socket = opened.connection.socket
    speak(socket, timed = false)
    runCurrent()
    advanceTimeBy(400) // 20 % di 39 caratteri: «Allora t», arrotondato a «Allora»
    socket.serverSend(GeminiLiveMessages.interrupted())
    runCurrent()
    assertEquals(LiveState.Listening, opened.session.state.value)
    socket.serverSend(GeminiLiveMessages.turnComplete())
    runCurrent()
    val summary = opened.session.close()
    val aria = summary.turns.single { it.who == LiveWho.Assistant }
    assertTrue(aria.interrupted)
    assertEquals("Allora", aria.text)
  }

  @Test
  fun `coi tempi per parola il taglio e' esatto`() = runTest {
    val h = LiveHarness(this)
    val audio = h.audio()
    val opened = h.open(audio = audio)
    val socket = opened.connection.socket
    speak(socket, timed = true)
    runCurrent()
    advanceTimeBy(800) // fine di «Allora» (250), «ti» (500), «dicevo» (750); «che» finisce a 1000
    socket.serverSend(GeminiLiveMessages.interrupted())
    runCurrent()
    val interrupted = h.events.filterIsInstance<LiveEvent.Interrupted>().single()
    assertTrue(interrupted.exact)
    assertEquals(800L, interrupted.playedMillis)
    assertEquals("Allora ti dicevo", interrupted.heardText)
    opened.session.close()
  }

  @Test
  fun `il tocco sulla Perla fa lo stesso e ferma il servizio senza chiedere una risposta nuova`() = runTest {
    val h = LiveHarness(this)
    val audio = h.audio()
    val opened = h.open(audio = audio)
    val socket = opened.connection.socket
    speak(socket, timed = false)
    runCurrent()
    advanceTimeBy(1_000)
    opened.session.interrupt()
    runCurrent()
    assertEquals(1, audio.flushes.size)
    assertEquals(LiveState.Listening, opened.session.state.value)
    val interrupted = h.events.filterIsInstance<LiveEvent.Interrupted>().single()
    assertEquals(1_000L, interrupted.playedMillis)
    val tap = opened.connection.sentJson().mapNotNull { it["clientContent"] as? JsonObject }.single()
    assertEquals("false", tap["turnComplete"]!!.jsonPrimitive.content)
    assertTrue(tap["turns"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content.isNotBlank())

    // Il resto del turno interrotto che il servizio manda ancora non suona.
    val played = audio.played.size
    socket.serverSend(GeminiLiveMessages.audio(LivePcmSamples.tone(440.0, 100, 24_000)))
    socket.serverSend(GeminiLiveMessages.outputTranscription(" e anche dopodomani"))
    runCurrent()
    assertEquals(played, audio.played.size)
    socket.serverSend(GeminiLiveMessages.turnComplete())
    runCurrent()
    // Il turno dopo invece suona.
    socket.serverSend(GeminiLiveMessages.audio(LivePcmSamples.tone(440.0, 100, 24_000)))
    runCurrent()
    assertEquals(played + 1, audio.played.size)
    val summary = opened.session.close()
    // Il turno dopo ha solo audio, nessuna parola sentita: non diventa una riga vuota nella chat.
    assertEquals(listOf("Allora ti dicevo"), summary.turns.filter { it.who == LiveWho.Assistant }.map { it.text })
  }
}

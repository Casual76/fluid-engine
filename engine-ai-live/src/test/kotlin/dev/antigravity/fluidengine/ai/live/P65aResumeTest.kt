package dev.antigravity.fluidengine.ai.live

import dev.antigravity.fluidengine.ai.live.testing.GeminiLiveMessages
import dev.antigravity.fluidengine.ai.live.testing.LivePcmSamples
import dev.antigravity.fluidengine.ai.net.AiError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** P-65a § 9.1 prova 5: goAway → riapertura con la maniglia senza perdere niente; la rete che cade → tre tentativi, poi fine. */
class P65aResumeTest {
  private fun frame() = PcmFrame(LivePcmSamples.tone(300.0, 20, 16_000), 16_000)

  @Test
  fun `goAway riapre con la maniglia, chiude il canale vecchio e tiene turni e consumi`() = runTest {
    val h = LiveHarness(this)
    val audio = h.audio()
    val opened = h.open(audio = audio)
    val first = opened.connection.socket
    first.serverSend(GeminiLiveMessages.inputTranscription("Ciao Aria"))
    first.serverSend(GeminiLiveMessages.outputTranscription("Ciao Alessio"))
    first.serverSend(GeminiLiveMessages.audio(LivePcmSamples.tone(440.0, 200, 24_000)))
    first.serverSend(GeminiLiveMessages.turnComplete())
    first.serverSend(GeminiLiveMessages.resumption("maniglia-2"))
    runCurrent()

    first.serverSend(GeminiLiveMessages.goAway(5_000))
    val second = h.transport.next()
    // Il microfono continua mentre si riapre: quei fotogrammi non vanno persi.
    audio.push(frame(), frame())
    advanceTimeBy(60)
    runCurrent()
    val setup = second.socket.serverReceiveJson()!!["setup"]!!.jsonObject
    assertEquals("maniglia-2", setup["sessionResumption"]!!.jsonObject["handle"]!!.jsonPrimitive.content)
    assertEquals("models/gemini-4-live", setup["model"]!!.jsonPrimitive.content)
    second.socket.serverSend(GeminiLiveMessages.setupComplete())
    runCurrent()

    assertTrue(first.closedByClient)
    assertEquals(1000, first.closeCode)
    assertTrue(h.events.contains(LiveEvent.Warning(LiveWarning.Resumed)))
    assertTrue(h.events.none { it is LiveEvent.Failed })
    val audioOnSecond = second.sentJson().count { (it["realtimeInput"] as? JsonObject)?.get("audio") != null }
    assertEquals(2, audioOnSecond)
    assertTrue(opened.session.state.value == LiveState.Listening)
    // La ripresa non rimanda la chat iniziale: il servizio ce l'ha gia'.
    assertTrue(second.sentJson().none { it["clientContent"] != null })

    second.socket.serverSend(GeminiLiveMessages.inputTranscription("Che ore sono?"))
    second.socket.serverSend(GeminiLiveMessages.outputTranscription("Sono le dieci"))
    second.socket.serverSend(GeminiLiveMessages.turnComplete())
    runCurrent()
    val summary = opened.session.close()
    assertEquals(listOf("Ciao Aria", "Ciao Alessio", "Che ore sono?", "Sono le dieci"), summary.turns.map { it.text })
    assertEquals(200L, summary.usage.audioOutMillis)
  }

  @Test
  fun `la rete che cade fa tre tentativi con la maniglia e poi Ended(Network)`() = runTest {
    val h = LiveHarness(this)
    val audio = h.audio()
    val opened = h.open(audio = audio)
    h.transport.failNext = 3
    opened.connection.socket.drop()
    runCurrent()
    assertEquals(LiveState.Reconnecting(1), opened.session.state.value)
    advanceTimeBy(501)
    runCurrent()
    assertEquals(LiveState.Reconnecting(2), opened.session.state.value)
    advanceTimeBy(2_001)
    runCurrent()
    assertEquals(LiveState.Reconnecting(3), opened.session.state.value)
    advanceTimeBy(5_001)
    runCurrent()
    assertEquals(LiveState.Ended(LiveEnd.Network), opened.session.state.value)
    assertEquals(0, h.transport.failNext) // tre aperture tentate, tutte cadute
    assertTrue(h.events.last() is LiveEvent.Failed && (h.events.last() as LiveEvent.Failed).error is AiError.Network)
    assertTrue(audio.closed)
    assertEquals(LiveEnd.Network, opened.session.close().end)
  }

  @Test
  fun `se un tentativo riesce la conversazione continua sul canale nuovo`() = runTest {
    val h = LiveHarness(this)
    val opened = h.open()
    opened.connection.socket.serverSend(GeminiLiveMessages.resumption("maniglia-9"))
    runCurrent()
    h.transport.failNext = 1
    opened.connection.socket.drop()
    advanceTimeBy(501)
    runCurrent()
    advanceTimeBy(2_001)
    val again = h.transport.next()
    runCurrent()
    val setup = again.socket.serverReceiveJson()!!["setup"]!!.jsonObject
    assertEquals("maniglia-9", setup["sessionResumption"]!!.jsonObject["handle"]!!.jsonPrimitive.content)
    again.socket.serverSend(GeminiLiveMessages.setupComplete())
    runCurrent()
    assertEquals(LiveState.Listening, opened.session.state.value)
    assertTrue(h.events.contains(LiveEvent.Warning(LiveWarning.Resumed)))
    opened.session.close()
  }

  @Test
  fun `una chiusura per la quota non si riprova - Failed col 429 e fine`() = runTest {
    val h = LiveHarness(this)
    val opened = h.open()
    opened.connection.socket.serverClose(1011, "RESOURCE_EXHAUSTED: quota exceeded")
    runCurrent()
    assertEquals(LiveState.Ended(LiveEnd.Error), opened.session.state.value)
    val failed = h.events.filterIsInstance<LiveEvent.Failed>().single()
    assertTrue(failed.error is AiError.RateLimited)
    assertEquals(1, h.transport.connections.size)
  }

  @Test
  fun `pausa e ripresa - il canale si chiude pulito e si riapre con la maniglia`() = runTest {
    val h = LiveHarness(this)
    val opened = h.open()
    opened.session.pause(LivePause.Call)
    runCurrent()
    assertEquals(LiveState.Paused(LivePause.Call), opened.session.state.value)
    assertEquals(1000, opened.connection.socket.closeCode)
    val resuming = backgroundScope.launchResume(opened.session)
    val again = h.transport.next()
    runCurrent()
    assertEquals("maniglia-1", again.socket.serverReceiveJson()!!["setup"]!!.jsonObject["sessionResumption"]!!.jsonObject["handle"]!!.jsonPrimitive.content)
    again.socket.serverSend(GeminiLiveMessages.setupComplete())
    runCurrent()
    assertTrue(resuming.isCompleted)
    assertEquals(LiveState.Listening, opened.session.state.value)
    opened.session.close()
  }

  private fun CoroutineScope.launchResume(session: LiveSession) = launch { session.resume() }
}

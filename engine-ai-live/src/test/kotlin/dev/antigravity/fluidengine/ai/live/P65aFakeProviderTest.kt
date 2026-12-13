package dev.antigravity.fluidengine.ai.live

import dev.antigravity.fluidengine.ai.live.testing.FakeLiveAudioIo
import dev.antigravity.fluidengine.ai.live.testing.FakeLiveVoiceProvider
import dev.antigravity.fluidengine.ai.live.testing.LivePcmSamples
import dev.antigravity.fluidengine.ai.live.testing.liveScript
import dev.antigravity.fluidengine.ai.live.testing.liveTestClock
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.ToolSpec
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import java.util.Collections
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P-65a · Il servizio finto dei testFixtures, come lo usera' PampAI: uno script con una frase, un'interruzione, uno strumento,
 * un goAway con la ripresa, una rete caduta e i consumi, contro la sessione vera dell'engine.
 */
class P65aFakeProviderTest {
  @Test
  fun `lo script recita una conversazione intera e la sessione la riporta tutta`() = runTest {
    val script = liveScript {
      onUserSpeech {
        hear("Ciao Aria")
        say("Ciao Alessio, dimmi", millis = 800)
      }
      onUserSpeech {
        hear("Ricordami il dentista")
        toolCall("crea_promemoria", args = buildJsonObject { put("testo", "dentista") })
        say("Fatto, domani alle nove ti ricordo il dentista", millis = 2_000, wordTimes = true)
        interruptAfter(1_000)
      }
      goAway(timeLeft = 5_000)
      resumeWithHandle()
      onUserSpeech { say("Eccomi", millis = 400) }
      dropConnection()
      usage(audioIn = 1_500, audioOut = 600)
    }
    val provider = FakeLiveVoiceProvider(script, testScheduler)
    assertEquals(ProviderId.GEMINI, provider.provider)
    val audio = FakeLiveAudioIo(clock = liveTestClock(testScheduler))
    val calls = Collections.synchronizedList(mutableListOf<String>())
    val session = provider.open(
      LiveSessionConfig(
        models = listOf("gemini-4-live"),
        systemInstruction = "Sei Aria.",
        tools = listOf(ToolSpec("crea_promemoria", "Crea un promemoria", buildJsonObject { put("type", "object") })),
      ),
      audio,
    ) { call ->
      calls += call.name
      LiveToolReply.Done(ToolOutput("promemoria creato"))
    }
    val events = Collections.synchronizedList(mutableListOf<LiveEvent>())
    backgroundScope.launch { session.events.collect { events += it } }

    fun speak() = audio.push(PcmFrame(LivePcmSamples.tone(250.0, 20, 16_000), 16_000))
    speak()
    advanceTimeBy(1_000)
    speak()
    advanceTimeBy(3_000)
    speak()
    advanceTimeBy(1_000)
    runCurrent()
    advanceTimeBy(10_000) // la rete caduta, il primo tentativo con la maniglia, i consumi
    runCurrent()

    assertEquals(listOf("crea_promemoria"), calls)
    assertEquals("call-1", script.log.toolResponses.single()["id"]!!.jsonPrimitive.content)
    val handles = script.log.setups.map { it["sessionResumption"]!!.jsonObject["handle"]?.jsonPrimitive?.content }
    assertEquals(listOf(null, "maniglia-1", "maniglia-2"), handles) // nuova, dopo goAway, dopo la rete caduta
    assertEquals(2, events.count { it == LiveEvent.Warning(LiveWarning.Resumed) })
    val interrupted = events.filterIsInstance<LiveEvent.Interrupted>().single()
    assertTrue(interrupted.exact)
    assertEquals("Fatto, domani alle nove", interrupted.heardText) // 4 parole su 8 in 1 s su 2
    assertEquals(LiveCertainty.REPORTED, events.filterIsInstance<LiveEvent.Usage>().last().total.certainty)

    val summary = session.close()
    assertEquals(
      listOf("Ciao Aria", "Ciao Alessio, dimmi", "Ricordami il dentista", "Fatto, domani alle nove", "Eccomi"),
      summary.turns.map { it.text },
    )
    assertEquals(listOf(false, false, false, true, false), summary.turns.map { it.interrupted })
    assertTrue(audio.closed)
    assertTrue(script.log.audioFrames >= 3)
  }
}

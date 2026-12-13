package dev.antigravity.fluidengine.ai.live

import dev.antigravity.fluidengine.ai.live.testing.LivePcmSamples
import java.util.Base64
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** P-65a § 9.1 prova 2: i fotogrammi vanno al servizio a 16 kHz, anche dal microfono a 48 kHz, e il base64 e' giusto. */
class P65aAudioTest {
  private fun rms(samples: ShortArray, from: Int = 0, to: Int = samples.size): Double {
    var sum = 0.0
    for (i in from until to) sum += samples[i].toDouble() * samples[i]
    return sqrt(sum / (to - from))
  }

  /** I passaggi da negativo a positivo: un tono di f Hz lungo un secondo ne ha f. */
  private fun upCrossings(samples: ShortArray, from: Int, to: Int): Int =
    (from + 1 until to).count { samples[it - 1] < 0 && samples[it] >= 0 }

  private fun sentAudio(opened: LiveHarness.Opened): Pair<List<String>, ByteArray> {
    val audio = opened.connection.sentJson().mapNotNull { (it["realtimeInput"] as? JsonObject)?.get("audio")?.jsonObject }
    val mimes = audio.map { it["mimeType"]!!.jsonPrimitive.content }
    val bytes = audio.map { Base64.getDecoder().decode(it["data"]!!.jsonPrimitive.content) }.fold(ByteArray(0)) { a, b -> a + b }
    return mimes to bytes
  }

  @Test
  fun `il microfono a 48 kHz arriva a 16 kHz, col tono a 1 kHz intatto`() = runTest {
    val h = LiveHarness(this)
    val audio = h.audio(rate = 48_000)
    val opened = h.open(audio = audio)
    val tone = LivePcmSamples.tone(1_000.0, 1_000, 48_000, amplitude = 0.5)
    tone.toList().chunked(1_920).forEach { audio.push(PcmFrame(it.toByteArray(), 48_000)) } // 20 ms ciascuno
    advanceTimeBy(1_200)
    runCurrent()

    val (mimes, bytes) = sentAudio(opened)
    assertTrue(mimes.isNotEmpty() && mimes.all { it == "audio/pcm;rate=16000" })
    val out = LivePcmSamples.toShorts(bytes)
    // Un secondo a 16 kHz, meno il ritardo del filtro (circa un millisecondo).
    assertTrue("campioni: ${out.size}", abs(out.size - 16_000) <= 64)
    val crossings = upCrossings(out, 200, 16_000 - 200)
    assertTrue("passaggi: $crossings", abs(crossings - 975) <= 3) // 1 kHz su 975 ms
    val expected = 0.5 * 32767 / sqrt(2.0)
    val measured = rms(out, 200, out.size - 200)
    assertTrue("rms $measured contro $expected", abs(measured - expected) / expected < 0.03)
    opened.session.close()
  }

  @Test
  fun `il passa-basso viene prima di scartare i campioni - un fischio a 10 kHz non ripiega nella banda`() {
    val resampler = LiveResampler(48_000, 16_000)
    val whistle = LivePcmSamples.toShorts(LivePcmSamples.tone(10_000.0, 500, 48_000, amplitude = 0.5))
    val out = resampler.process(whistle)
    val residual = rms(out, 100, out.size - 100) / rms(whistle)
    assertTrue("residuo $residual", residual < 0.01)
    // A 16 kHz senza filtro, 10 kHz diventerebbe un tono a 6 kHz forte quanto l'originale.
  }

  @Test
  fun `a flusso, a pezzi o tutto insieme da lo stesso risultato`() {
    val tone = LivePcmSamples.toShorts(LivePcmSamples.tone(700.0, 300, 44_100, amplitude = 0.4))
    val whole = LiveResampler(44_100, 16_000).process(tone)
    val chunked = LiveResampler(44_100, 16_000).let { r -> tone.toList().chunked(441).flatMap { r.process(it.toShortArray()).toList() } }
    assertEquals(whole.size, chunked.size)
    assertArrayEquals(whole, chunked.toShortArray())
  }

  @Test
  fun `a 16 kHz i byte passano identici e il base64 si rilegge uguale`() = runTest {
    val h = LiveHarness(this)
    val audio = h.audio(rate = 16_000)
    val opened = h.open(audio = audio)
    val frames = (0 until 5).map { LivePcmSamples.tone(300.0 + it * 100, 20, 16_000) }
    frames.forEach { audio.push(PcmFrame(it, 16_000)) }
    advanceTimeBy(200)
    runCurrent()
    val (_, bytes) = sentAudio(opened)
    assertArrayEquals(frames.fold(ByteArray(0)) { a, b -> a + b }, bytes)
    opened.session.close()
  }

  @Test
  fun `col muto al servizio va silenzio della stessa durata e il livello d'ingresso e' zero`() = runTest {
    val h = LiveHarness(this)
    val audio = h.audio()
    val opened = h.open(audio = audio)
    opened.session.setMuted(true)
    audio.push(PcmFrame(LivePcmSamples.tone(500.0, 20, 16_000), 16_000))
    advanceTimeBy(40)
    runCurrent()
    val (_, bytes) = sentAudio(opened)
    assertEquals(640, bytes.size)
    assertTrue(bytes.all { it == 0.toByte() })
    assertEquals(0f, opened.session.inputLevel())
    opened.session.setMuted(false)
    assertTrue(opened.session.inputLevel() > 0.5f) // l'ultimo fotogramma era un tono a meta' scala
    opened.session.close()
  }
}

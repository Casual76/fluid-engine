// I numeri attesi vengono da `readAnalyser`, `shape` e `follow` di voiceDriver.ts (Voice Glow, Libraries.dev, commit
// 9194b0e215390773abbc753da506b35a081ad501, Copyright (c) 2026 Jakub Antalik, MIT: LICENSES/LibrariesDev-VoiceGlow.md),
// eseguite con node sugli stessi campioni. L'`AnalyserNode` è un doppio: i 1024 campioni più recenti in Float32Array,
// zeri prima che arrivi l'audio. Un passo ogni 800 campioni a 48 kHz.
package dev.antigravity.fluidengine.aiui.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class P78VoiceMeterTest {
  private val rate = 48_000

  private fun tone(amplitude: Double, hz: Double, n: Int): Short = (amplitude * sin(2 * PI * hz * n / rate) * 32767).toInt().toShort()

  /** Park–Miller: esatto anche in doppia precisione, quindi uguale in node. */
  private class Noise(var x: Long = 7) {
    fun next(): Double { x = x * 16807 % 2147483647; return x.toDouble() / 2147483647 }
  }

  @Test fun silenceStaysAtZero() {
    val meter = FluidVoiceMeter(rate)
    meter.write(ShortArray(rate))
    assertEquals(0f, meter.rms, 0f)
    assertEquals(0f, meter.drive, 0f)
    assertEquals(0f, meter.level, 0f)
  }

  @Test fun theWindowIsAlways1024SamplesStartingFromSilence() {
    // A 16 kHz il primo passo arriva dopo 266 campioni: l'analizzatore li divide per 1024, non per 266.
    val meter = FluidVoiceMeter(16_000)
    meter.write(ShortArray(266) { 3276 })
    assertEquals(3276 / 32768.0 * Math.sqrt(266 / 1024.0), meter.rms.toDouble(), 1e-6)
    meter.write(ShortArray(1024) { 3276 })
    assertEquals(3276 / 32768.0, meter.rms.toDouble(), 1e-6)
  }

  @Test fun aToneRisesWithTheAttackAndFallsWithTheReleaseOfTheOriginal() {
    val meter = FluidVoiceMeter(rate)
    val expected = floatArrayOf(.5365195f, .7852373f, .9538881f, .3031941f)
    val marks = intArrayOf(12_000, 24_000, 48_000, 96_000)
    val pcm = ShortArray(96_000) { if (it < 48_000) tone(.1, 440.0, it) else 0 }
    var from = 0
    marks.forEachIndexed { i, end ->
      meter.write(pcm, from, end - from)
      from = end
      assertEquals("campione $end", expected[i], meter.level, 2e-5f)
      if (i == 2) {
        assertEquals(.1 / Math.sqrt(2.0), meter.rms.toDouble(), 1e-3)
        assertEquals(1f, meter.drive, 0f)
      }
    }
  }

  @Test fun quietNoiseStaysUnderTheThresholdAndLoudNoiseOpensIt() {
    for ((amplitude, expected) in listOf(.001 to 0f, .05 to .7346829f)) {
      val noise = Noise()
      val meter = FluidVoiceMeter(rate)
      meter.write(ShortArray(rate) { ((noise.next() * 2 - 1) * amplitude * 32767).toInt().toShort() })
      assertEquals("rumore $amplitude", expected, meter.level, 2e-5f)
    }
  }

  @Test fun aPeakIsRoundedOffAndReleased() {
    val meter = FluidVoiceMeter(rate)
    val pcm = ShortArray(120_000) { if (it == 23_999) 32767 else 0 }
    var max = 0f
    var i = 0
    val seen = mutableListOf<Float>()
    while (i < pcm.size) {
      meter.write(pcm, i, 400)
      i += 400
      max = maxOf(max, meter.level)
      if (i == 28_000 || i == 72_000 || i == 120_000) seen += meter.level
    }
    assertEquals(.0780255f, max, 2e-5f)
    listOf(.0722055f, .0248691f, .0077744f).forEachIndexed { k, v -> assertEquals("dopo il picco $k", v, seen[k], 2e-5f) }
  }

  @Test fun inputSettingsFollowTheOriginal() {
    val meter = FluidVoiceMeter(rate, sensitivity = 1f, threshold = .1f, attackMillis = 50, releaseMillis = 2000)
    val expected = floatArrayOf(.2361666f, .2428790f, .2143399f, .1891543f, .1669281f, .1473135f)
    val pcm = ShortArray(72_000) { if (it < 24_000) tone(.05, 220.0, it) else 0 }
    for (k in 0 until 6) {
      meter.write(pcm, k * 12_000, 12_000)
      assertEquals("passo $k", expected[k], meter.level, 2e-5f)
    }
  }

  @Test fun blockSizeDoesNotChangeTheNumbers() {
    val pcm = ShortArray(60_000) { tone(.08, 300.0, it) }
    val one = FluidVoiceMeter(rate).apply { write(pcm) }
    val small = FluidVoiceMeter(rate)
    var i = 0
    while (i < pcm.size) {
      val n = minOf(160, pcm.size - i)
      small.write(pcm, i, n)
      i += n
    }
    assertEquals(one.level, small.level, 0f)
    assertEquals(one.drive, small.drive, 0f)
    small.reset()
    assertEquals(0f, small.level, 0f)
    small.write(ShortArray(800))
    assertEquals(0f, small.level, 0f)
  }

  @Test fun badArgumentsAndSettingsAreHandled() {
    assertThrows(IllegalArgumentException::class.java) { FluidVoiceMeter(0) }
    val meter = FluidVoiceMeter(16_000, sensitivity = Float.NaN, threshold = Float.POSITIVE_INFINITY)
    assertThrows(IllegalArgumentException::class.java) { meter.write(ShortArray(4), 2, 3) }
    meter.write(ShortArray(16_000) { if (it % 2 == 0) Short.MAX_VALUE else Short.MIN_VALUE })
    assertTrue(meter.level in 0f..1f)
    assertEquals(1f, meter.drive, 0f)
    assertTrue(meter.level > .9f)
  }
}

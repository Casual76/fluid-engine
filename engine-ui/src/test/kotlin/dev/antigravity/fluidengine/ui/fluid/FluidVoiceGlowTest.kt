package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.glass.field.GlassShaderSources
import dev.antigravity.fluidengine.ui.glass.field.GlassWarmFamily
import dev.antigravity.fluidengine.ui.glass.field.GlassWarmStep
import dev.antigravity.fluidengine.ui.glass.field.GlassWarmUpCore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

internal fun voiceGlowSignal(n: Int) = when (n) {
  in 31..90 -> .75f
  in 91..120 -> .25f
  else -> 0f
}

class FluidVoiceGlowTest {
  private val field = VoiceGlowSpec(FluidVoiceGlowStyle(), true)
  private val dt = 1.0 / 60

  @Test fun warmingTheAppDoesNotProbeVoiceUntilItIsRequested() {
    val asked = mutableListOf<String>()
    val core = GlassWarmUpCore(agsl = { true }, usable = { asked += it.name; true })
    assertTrue(core.request(GlassWarmFamily.Slab, gpuWindow = true))
    while (core.pending) core.run(checkNotNull(core.next())) {}
    assertTrue(GlassShaderSources.VoiceGlow.name !in asked)
    assertTrue(!GlassWarmFamily.VoiceGlow.earlyEligible)
    assertTrue(core.request(GlassWarmFamily.VoiceGlow, gpuWindow = true))
    assertEquals(GlassWarmStep.VoiceGlow, core.next())
    core.run(GlassWarmStep.VoiceGlow) {}
    assertEquals(1, asked.count { it == GlassShaderSources.VoiceGlow.name })
    assertTrue(!core.request(GlassWarmFamily.VoiceGlow, gpuWindow = true))
  }

  @Test fun interruptedSweepLiftsTheMaskGraduallyAtTheCorner() {
    val s = VoiceGlowSpec(FluidVoiceGlowStyle(cornerRadius = 24.dp), true)
    val motion = VoiceGlowMotion()
    val frame = VoiceGlowFrame()
    var previous = 0f
    for (n in 1..129) {
      motion.step(dt, if (n <= 60) .9f else 0f, s, processing = n in 86..104 || n >= 110)
      frame.update(s, motion, 350f, 108f, 2f)
      val height = frame.beam[1]
      assertTrue("frame $n: $previous → $height", abs(height - previous) < 8f)
      previous = height
    }
    assertTrue(previous > 20f)
  }

  @Test fun normalizedDriverMatchesSixtySixIndependentUpstreamSamples() {
    // VoiceBeam 0.5.0, getLevel, 60 Hz. Il punto 28 di bandPoints può stare sotto l'elemento.
    val envelope = floatArrayOf(0.000000f, 0.000000f, 0.047000f, 0.504540f, 0.738328f, 0.896856f, 0.889967f, 0.738621f, 0.724444f, 0.412976f, 0.230902f)
    val energy = floatArrayOf(0.091812f, 0.141126f, 0.182904f, 0.584233f, 0.783899f, 0.915152f, 0.909436f, 0.777744f, 0.765313f, 0.472176f, 0.267953f)
    val rows = StringBuilder("preset,dark,frame,envelope,energy,y,errorEnvelope,errorEnergy,errorY\n")
    for (preset in FluidVoiceGlowPreset.entries) for (dark in listOf(true, false)) {
      val (width, height, radius) = when (preset) {
        FluidVoiceGlowPreset.Field -> Triple(350f, 108f, 24)
        FluidVoiceGlowPreset.Pill -> Triple(150f, 44f, 22)
        FluidVoiceGlowPreset.Mobile -> Triple(393f, 852f, 44)
      }
      val expected = when (preset) {
        FluidVoiceGlowPreset.Field -> if (dark) floatArrayOf(
          119.404025f, 117.042895f, 115.042537f, 95.826921f, 86.266919f, 79.982521f, 80.256218f, 86.561597f, 87.156828f, 101.192195f, 110.970391f,
        ) else floatArrayOf(
          118.170068f, 115.146164f, 112.584301f, 87.974829f, 75.731317f, 67.682878f, 68.033401f, 76.108711f, 76.871025f, 94.846144f, 107.369097f,
        )
        FluidVoiceGlowPreset.Pill -> floatArrayOf(
          46.464842f, 45.816464f, 45.267154f, 39.990445f, 37.365218f, 35.639490f, 35.714648f, 37.446138f, 37.609592f, 41.463778f, 44.148922f,
        )
        FluidVoiceGlowPreset.Mobile -> floatArrayOf(
          885.633564f, 879.152538f, 873.661788f, 820.917171f, 794.676082f, 777.426145f, 778.177410f, 795.484938f, 797.118778f, 835.644219f, 862.484224f,
        )
      }
      val spec = VoiceGlowSpec(FluidVoiceGlowStyle(preset, cornerRadius = radius.dp), dark)
      val m = VoiceGlowMotion()
      val f = VoiceGlowFrame()
      val samples = listOf(1, 30, 31, 45, 60, 90, 91, 120, 121, 150, 180)
      for (n in 1..180) {
        m.step(dt, voiceGlowSignal(n), spec)
        val i = samples.indexOf(n)
        if (i < 0) continue
        f.update(spec, m, width, height, 1f)
        val y = height - f.ridge(width/2)
        assertEquals(envelope[i], m.level, .000002f)
        assertEquals(energy[i], m.energy, .000002f)
        assertEquals(expected[i], y, .0002f)
        rows.appendLine(listOf(preset, dark, n, m.level, m.energy, y, abs(m.level-envelope[i]),
          abs(m.energy-energy[i]), abs(y-expected[i])).joinToString(","))
      }
    }
    System.getenv("VOICE_GLOW_PROOFS")?.let { File(it, "parity.csv").writeText(rows.toString()) }
  }

  @Test fun phaseBandsAndColourFollowTheManualGetter() {
    val m = VoiceGlowMotion()
    repeat(60) { m.step(dt, .5f, field) }
    assertEquals(.774708f, m.level, .000002f)
    assertEquals(29.85643f, m.phase * field.span, .0001f)
    assertEquals(-20.78461f, m.hue(field), .0001f)
    val f = VoiceGlowFrame()
    f.update(field, m, 350f, 100f, 1f)
    assertEquals(1.705f, f.beam[2] / (170f * .75f), .0006f)
    assertEquals(1.061f, f.lobes[3] / (52f * .75f * 1.477f), .001f)
    repeat(60) { m.step(dt, 0f, field) }
    assertEquals(.242183f, m.level, .000002f)
    assertEquals(56.08819f, m.phase * field.span, .0001f)
  }

  @Test fun gateGainTimeConstantsAndBadSamples() {
    val s = VoiceGlowSpec(FluidVoiceGlowStyle(threshold = .2f, sensitivity = 2f, idle = 0f), true)
    val m = VoiceGlowMotion()
    for (v in listOf(-1f, 0f, Float.NaN, Float.POSITIVE_INFINITY, .1f)) m.step(dt, v, s)
    assertEquals(0f, m.level, 0f)
    repeat(13) { m.step(.025, .5f, s) }
    assertEquals(.6321206f, m.level, .000001f)
    repeat(43) { m.step(.020, 0f, s) }
    assertEquals(.2325442f, m.level, .000001f)
    repeat(480) { m.step(.025, 0f, s) }
    assertTrue(m.settled)
    assertTrue(m.energy < .000001f)
  }

  @Test fun interruptedGatherAndFadeAreContinuousAndReversible() {
    val m = VoiceGlowMotion()
    val f = VoiceGlowFrame()
    repeat(90) { m.step(dt, .5f, field) }
    var x = 175f
    var low = x
    var high = x
    for (n in 1..300) {
      val before = m.gather
      m.step(dt, .5f, field, processing = n !in 18..26 && n !in 170..178 && n < 244)
      f.update(field, m, 350f, 108f, 1f)
      assertTrue(abs(before - m.gather) < .043f)
      assertTrue(abs(f.beam[0]-x) < 10f)
      x = f.beam[0]
      low = min(low, x)
      high = max(high, x)
    }
    assertTrue(low < 40f && high > 310f)
    assertEquals(175f, x, .0001f)
    repeat(15) { m.step(dt, 1f, field, active = false) }
    assertEquals(.5f, m.presence, .00001f)
    m.step(dt, 1f, field)
    assertTrue(m.presence in .501f.. .56f)
    repeat(31) { m.step(dt, 0f, field, active = false) }
    assertEquals(0f, m.presence, 0f)
  }

  @Test fun reducedMotionDoesNotDriftAndTheBeamStaysCentred() {
    val m = VoiceGlowMotion()
    repeat(60) { m.step(dt, 1f, field, processing = true) }
    repeat(150) {
      m.step(dt, .5f, field, reduced = true, processing = true)
      assertEquals(0f, m.phase, 0f)
      assertEquals(0f, m.offset, 0f)
      assertEquals(.78f, m.energy, 0f)
      assertEquals(0f, m.hue(field), 0f)
      assertEquals(0f, m.warp, 0f)
    }
    m.step(dt, 0f, field, active = false, reduced = true)
    assertEquals(0f, m.presence, 0f)
  }

  @Test fun allStylesHaveFiniteUniformsIncludingTinyHostsAndReverseFlow() {
    for (dark in listOf(true, false)) for (p in FluidVoiceGlowPreset.entries)
      for (look in FluidVoiceGlowLook.entries) for (palette in FluidVoiceGlowPalette.entries) {
        val style = FluidVoiceGlowStyle(p, palette, FluidVoiceGlowColors(center = Color.Red), look,
          scale = Float.NaN, flow = -72f, strength = Float.NaN)
        val s = VoiceGlowSpec(style, dark)
        val m = VoiceGlowMotion()
        val f = VoiceGlowFrame()
        repeat(75) { m.step(dt, 1f, s, processing = it > 30) }
        f.update(s, m, 2f, 1f, 4f)
        assertTrue(m.phase in 0f..1f)
        assertTrue(f.host[2] in 0f.. .5f)
        f.uniforms { name, values -> assertTrue(name, values.all { it.isFinite() }) }
        assertTrue(f.ink.all { it in 0f..1f })
        assertEquals(0xffff0000.toInt(), s.tones[0])
      }
  }
}

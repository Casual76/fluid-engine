// Le misure del preset mobile vengono da presets.ts di Voice Glow (Libraries.dev, commit
// 9194b0e215390773abbc753da506b35a081ad501, Copyright (c) 2026 Jakub Antalik, MIT: LICENSES/LibrariesDev-VoiceGlow.md);
// il fascio dell'elaborazione dal prototipo T14.2 della Fluid Keyboard (D-109).
package dev.antigravity.fluidengine.ui.fluid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** K-12 · I valori di serie del fascio di Aria (D-109) e il fascio dell'elaborazione del prototipo. */
class K12D109DefaultsTest {
  private val d109 = FluidVoiceGlowStyle(preset = FluidVoiceGlowPreset.Mobile, sweep = FluidVoiceGlowSweep())
  private val dt = 1.0 / 60

  @Test fun theMobilePresetCarriesTheNumbersOfD109() {
    for (dark in listOf(true, false)) {
      val s = VoiceGlowSpec(d109, dark)
      assertEquals(1.25f, s.scale, 1e-6f)
      assertEquals(3f, s.reach, 0f)
      assertEquals(.45f, s.spread, 0f)
      assertEquals(60f, s.flow / s.scale, 1e-4f)
      assertEquals(70f, s.bend / s.scale, 1e-4f)
      assertEquals(if (dark) 1.8f else 1.7f, s.bandStrength, 0f)
      assertEquals(50f, s.bandOffset / s.scale, 1e-4f)
      assertEquals(1f, s.strength, 0f)
      assertEquals(.18f, s.idle, 0f)
      assertEquals(.015f, s.gate, 0f)
      assertEquals(.45, s.gatherSeconds, 1e-9)
      assertEquals(1.8, s.cycleSeconds, 1e-9)
      assertEquals(.78f, s.travel, 0f)
      assertEquals(.62f, s.held, 0f)
    }
    // distortion 0,62: lo spostamento della distorsione a voce piena.
    val s = VoiceGlowSpec(d109, true)
    val m = VoiceGlowMotion()
    val f = VoiceGlowFrame()
    repeat(60) { m.step(dt, .8f, s) }
    f.update(s, m, 393f, 852f, 1f)
    assertEquals(.62f, f.warp[0] / (120f * s.scale * (.15f + .85f * m.energy) * m.warp), 1e-5f)
  }

  @Test fun processingGathersInAQuarterTravelsAndReturns() {
    val s = VoiceGlowSpec(d109, true)
    val half = VoiceGlowMotion()
    repeat(10) { half.step(.0225, 0f, s, processing = true) }
    // A metà della raccolta la curva che rallenta alla fine ha già fatto i sette ottavi.
    assertEquals(.875f, half.gather, 1e-4f)

    val m = VoiceGlowMotion()
    repeat(27) { m.step(dt, 0f, s, processing = true) }
    // 0,45 s: raccolta finita, e un quarto del giro di 1,8 s. Il fascio è a 0,78 da un lato, fermo nel verso.
    assertEquals(1f, m.gather, 0f)
    assertEquals(.78f, m.offset, 1e-4f)
    assertEquals(0f, m.stretch, 1e-4f)
    assertEquals(.62f, m.energy, 1e-5f)
    repeat(27) { m.step(dt, 0f, s, processing = true) }
    // 0,9 s: mezzo giro, al centro alla massima velocità.
    assertEquals(0f, m.offset, 1e-4f)
    assertEquals(1f, m.stretch, 1e-4f)
    repeat(54) { m.step(dt, 0f, s, processing = true) }
    // 1,8 s: un giro intero, di nuovo al centro.
    assertEquals(0f, m.offset, 1e-4f)
    // Il ritorno rallenta anch'esso alla fine: a metà vale (1/2)³ = 1/8, non 7/8.
    repeat(14) { m.step(.45 / 28, 0f, s, processing = false) }
    assertEquals(.125f, m.gather, 1e-4f)
    repeat(14) { m.step(.45 / 28, 0f, s, processing = false) }
    assertEquals(0f, m.gather, 1e-5f)
    assertEquals("torna al livello vero", true, m.energy < .2f)
  }

  @Test fun reducedMotionKeepsANarrowStillBeamInTheMiddle() {
    val s = VoiceGlowSpec(d109, false)
    val m = VoiceGlowMotion()
    repeat(30) { m.step(dt, .4f, s) }
    repeat(5) {
      m.step(dt, .4f, s, processing = true, reduced = true)
      assertEquals(1f, m.gather, 0f)
      assertEquals(0f, m.offset, 0f)
      assertEquals(0f, m.stretch, 0f)
      assertEquals(0f, m.phase, 0f)
      assertEquals(5f, m.hue(s), 0f)
      assertEquals(.62f, m.energy, 0f)
    }
  }

  @Test fun reducedMotionFromSilenceIsAFixedReadablePose() {
    val s = VoiceGlowSpec(d109, true)
    val m = VoiceGlowMotion()
    m.step(0.0, 0f, s, reduced = true)
    assertEquals(.62f, m.energy, 0f)
    assertEquals(.62f, m.level, 0f)
    assertEquals(0f, m.gather, 0f)
    m.step(0.0, .9f, s, reduced = true)
    assertEquals(.62f, m.energy, 0f)
    // Senza il fascio di D-109 la luce di engine-ui tiene la sua scelta: la posa del livello letto.
    val plain = VoiceGlowSpec(FluidVoiceGlowStyle(), true)
    val n = VoiceGlowMotion()
    n.step(0.0, 0f, plain, reduced = true)
    assertEquals(.09f, n.energy, 1e-6f)
  }

  @Test fun reversingMidWayKeepsThePose() {
    val s = VoiceGlowSpec(d109, true)
    val m = VoiceGlowMotion()
    repeat(10) { m.step(.0225, 0f, s, processing = true) }
    val before = m.gather
    m.step(0.0, 0f, s, processing = false)
    assertEquals(before, m.gather, 1e-5f)
    m.step(0.0, 0f, s, processing = true)
    assertEquals(before, m.gather, 1e-5f)
  }

  @Test fun withoutSweepTheVoiceGlowKeepsItsOwnDirection() {
    val s = VoiceGlowSpec(FluidVoiceGlowStyle(preset = FluidVoiceGlowPreset.Mobile), true)
    assertNull(s.sweep)
    assertEquals(.6, s.gatherSeconds, 0.0)
    assertEquals(1f, s.travel, 0f)
    assertEquals(.78f, s.held, 0f)
    val m = VoiceGlowMotion()
    repeat(36) { m.step(dt, 0f, s, processing = true) }
    assertEquals(1f, m.gather, 0f)
    assertEquals(.78f, m.energy, 1e-5f)
  }
}

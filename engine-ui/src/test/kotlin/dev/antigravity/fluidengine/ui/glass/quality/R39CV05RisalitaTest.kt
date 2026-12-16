package dev.antigravity.fluidengine.ui.glass.quality

import dev.antigravity.fluidengine.ui.glass.quality.GlassOptics.Full
import dev.antigravity.fluidengine.ui.glass.quality.GlassOptics.Protected
import dev.antigravity.fluidengine.ui.glass.quality.GlassOptics.Reduced
import org.junit.Assert.*
import org.junit.Test

/** CV-05 · La stessa pagina per mezz'ora a 90 Hz, con una posa ogni quattro secondi. */
class R39CV05RisalitaTest {
  private val phone = GlassDeviceCapacity(5_905_580_032L, 256L shl 20, 256, false, gpu = GlassGpuClass.Low)
  private val cool = GlassConditions(1L shl 30, 200L shl 20, false, 0.2, GlassThermal.None, false)
  private val period = 11_111_111L

  private inner class Run(val policy: GlassQualityPolicy = GlassQualityPolicy(phone, cool, Full)) {
    var now = 1_000_000_000L
    var motion = 0L
    val rises = mutableListOf<Long>()
    val level get() = policy.decision.optics

    init { policy.onWindow(now, true, false, 0, period) }

    fun gesture(seconds: Int = 4, slow: Boolean = false) {
      policy.onWindow(now, true, true, 0, period)
      repeat(90 * seconds) { i ->
        now += period
        motion += period
        val work = if (slow && i % 2 == 0) 20_000_000L else 6_000_000L
        policy.onFrame(now + 1, now, work, 16_000_000L, work, GlassFrameEvidence.MeasuredApp)
      }
      now += 10
      val before = level
      policy.onWindow(now, true, false, 0, period)
      if (level > before) rises += motion
      now += 1_000_000_000L
    }
  }

  @Test fun inMezzOraUnaSolaProvaSeRidottoNonRegge() {
    val r = Run()
    repeat(450) { r.gesture(slow = r.level != Protected) }
    println("CV05 Ridotto instabile, salite a ${r.rises.map { it / 1e9 }} s")
    assertEquals(1, r.rises.size)
    assertTrue(r.rises.single() in 240_000_000_000L..244_000_000_000L)
    assertEquals(Protected, r.level)
  }

  @Test fun chiReggeSaleEPuoRestareAPieno() {
    val r = Run()
    repeat(60) { r.gesture() }
    assertEquals(Protected, r.level)
    r.gesture()
    assertEquals(Reduced, r.level)
    repeat(389) { r.gesture() }
    println("CV05 Ridotto stabile, salite a ${r.rises.map { it / 1e9 }} s")
    assertEquals(2, r.rises.size)
    assertTrue(r.rises.last() - r.rises.first() in 30_000_000_000L..34_000_000_000L)
    assertEquals(Full, r.level)
  }

  @Test fun ilCaloreELeRilettureNonBrucianoLaProva() {
    val r = Run()
    r.gesture(241)
    assertEquals(Reduced, r.level)
    r.policy.updateConditions(r.now, cool.copy(thermal = GlassThermal.SevereOrWorse))
    assertEquals(Protected, r.level)
    r.gesture(8, slow = true)
    r.policy.updateCapacity(r.now, phone)
    r.policy.updateConditions(r.now, cool)
    r.gesture(1)
    assertEquals(Reduced, r.level)
    r.gesture(31)
    assertEquals(Full, r.level)
  }

  @Test fun ilRifiutoValePerFinestreAperteEFutureMaNonPerIlProssimoProcesso() {
    val trial = GlassLowGpuTrial()
    fun window() = Run(GlassQualityPolicy(phone, cool, Full, Full, trial))
    val first = window()
    val other = window()
    other.gesture(239)
    first.gesture(241)
    first.gesture(8, slow = true)
    assertTrue(trial.refused)
    for (r in listOf(other, window())) {
      r.gesture(300)
      assertEquals(Protected, r.level)
      assertTrue(r.rises.isEmpty())
    }
    val fresh = Run()
    fresh.gesture(241)
    assertEquals(Reduced, fresh.level)
  }

  @Test fun ilRitornoDaUnSegnaleNonApreUnAltroMinutoDiProva() {
    val r = Run()
    r.gesture(241)
    r.now += 61_000_000_000L
    r.policy.updateConditions(r.now, cool.copy(lowMemory = true))
    assertEquals(Protected, r.level)
    r.now += 6_000_000_000L
    r.policy.updateConditions(r.now, cool)
    r.gesture(1)
    assertEquals(Reduced, r.level)
    r.gesture(8, slow = true)
    assertEquals(Protected, r.level)
    r.gesture(31)
    assertEquals(Reduced, r.level)
  }

  @Test fun spentoMantieneITrentaSecondiEIlFrenoProgressivo() {
    val r = Run(GlassQualityPolicy(phone, cool, Full, Full, GlassLowGpuTrial(enabled = false)))
    r.gesture(31)
    assertEquals(Reduced, r.level)
    r.gesture(8, slow = true)
    assertEquals(Protected, r.level)
    r.gesture(31)
    assertEquals(Protected, r.level)
    r.gesture(31)
    assertEquals(Reduced, r.level)
  }

  @Test fun ilRifiutoNonSiApplicaAlleAltreClassi() {
    val trial = GlassLowGpuTrial().apply { refuse() }
    for (gpu in listOf(GlassGpuClass.Unknown, GlassGpuClass.Mid, GlassGpuClass.High)) {
      val r = Run(GlassQualityPolicy(phone.copy(gpu = gpu), cool, Full, Full, trial))
      assertEquals(Reduced, r.level)
      r.gesture(31)
      assertEquals(Full, r.level)
    }
  }
}

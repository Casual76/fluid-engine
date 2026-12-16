package dev.antigravity.fluidengine.ui.glass.quality.android

import dev.antigravity.fluidengine.ui.glass.quality.*
import org.junit.Assert.*
import org.junit.Test

class R39CV05FasciaTest {
  @Test fun a52DaSocEDaScheda() {
    val profile = requireNotNull(GlassSimulation.parse("a52") { 0L })
    assertEquals("SM7125", profile.socName)
    assertEquals(GlassGpuClass.Low, profile.gpu)
    assertEquals(profile.gpu, GlassGpuTable.classify(null, null, board = "atoll"))
    assertEquals(256, profile.heapMiB)
    assertEquals(5_905_580_032L, profile.totalRamBytes)
  }

  @Test fun ilProfiloValeSoloPerGpuBasseAProtetto() {
    val policy = GlassQualityPolicy()
    val state = GlassRenderState(policy)
    for ((time, gpu) in listOf(GlassGpuClass.High, GlassGpuClass.Low, GlassGpuClass.Mid,
      GlassGpuClass.Low, GlassGpuClass.Unknown).withIndex()) {
      policy.updateCapacity(time.toLong(), GlassDeviceCapacity(gpu = gpu))
      state.update(policy)
      for (level in GlassOptics.entries) {
        state.optics = level
        assertEquals("$gpu $level", gpu == GlassGpuClass.Low && level == GlassOptics.Protected, state.simpleGlass)
      }
    }
  }
}

package dev.antigravity.fluidengine.media

import org.junit.Assert.*
import org.junit.Test

class FluidDeliveryThumbnailStateTest {
  @Test fun completionInsideTheGracePeriodNeverShowsTheEffect() {
    val state = FluidDeliveryThumbnailState()
    assertEquals(FluidDeliveryThumbnailPhase.Preparing, state.phase)
    assertTrue(state.look.step(0, reduced = false))
    state.finish(success = true)
    assertEquals(FluidDeliveryThumbnailPhase.Ready, state.phase)
    assertFalse(state.look.step(100_000_000, reduced = false))
    assertEquals(1f, state.look.reveal, 0f)
  }

  @Test fun progressUsesTheSharedClockAndFailureNeverTurnsIntoSuccess() {
    val state = FluidDeliveryThumbnailState()
    state.updateProgress(0.5f)
    assertEquals(FluidDeliveryThumbnailPhase.Transferring, state.phase)
    for (millis in 0L..1_000L step 10) state.look.step(millis * 1_000_000, reduced = true)
    assertEquals(0.5f, state.look.bar, 0.01f)
    assertEquals(0f, state.look.seed, 0f)
    state.finish(success = false)
    state.finish(success = true)
    state.updateProgress(1f)
    assertEquals(FluidDeliveryThumbnailPhase.Failed, state.phase)
    assertTrue(state.look.step(1_010_000_000, reduced = true))
    assertFalse(state.look.step(1_500_000_000, reduced = true))
    assertEquals(0.5f, state.look.bar, 0.01f)
    assertEquals(0f, state.look.barAlpha, 0f)
  }
}

package dev.antigravity.fluidengine.sample

import dev.antigravity.fluidengine.aiui.chat.FluidFollowAction
import dev.antigravity.fluidengine.aiui.chat.FluidFollowRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Esercita l'ingresso pubblico da un'app, senza accesso ai membri interni di engine-ai-ui. */
class R38P45DirectionTest {
  private fun step(follow: Boolean, from: Int, to: Int?, reveal: Boolean = false) =
    FluidFollowRule.observe(
      follow, scrolling = !reveal && from != to, direction = if (reveal) 0 else from.compareTo(to ?: Int.MAX_VALUE),
      distance = to, newItems = false, grew = false, revealed = reveal, slackPx = 96,
    )

  @Test fun directionMattersEvenAtTheSameDistance() {
    assertTrue(step(false, 44, 40).follow)
    assertFalse(step(false, 36, 40).follow)
    assertFalse(step(false, 40, 40).follow)
    assertFalse(step(true, 40, null).follow)
    assertFalse(step(false, 100, 97).follow)
    assertTrue(step(false, 100, 96).follow)
    val request = step(false, 100, null, reveal = true)
    assertTrue(request.follow)
    assertEquals(FluidFollowAction.ScrollToEnd, request.action)
  }

  @Test fun continuousMotionAndPauses() {
    var follow = true
    var distance = 0
    for (next in listOf(4, 8, 12, 16, 16, 16, 12, 8, 8, 4, 0)) {
      val decision = step(follow, distance, next)
      assertEquals(FluidFollowAction.None, decision.action)
      assertEquals(if (next == distance) follow else next < distance, decision.follow)
      follow = decision.follow
      distance = next
    }
  }
}

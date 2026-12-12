package dev.antigravity.fluidengine.aiui

import dev.antigravity.fluidengine.aiui.chat.FluidFollowAction
import dev.antigravity.fluidengine.aiui.chat.FluidFollowRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class R38P45FollowRuleTest {
  @Test fun fourPixelsDetachEvenInsideTheReturnMargin() {
    val up = FluidFollowRule.observe(true, true, -1, 4, false, false, false, 96)
    assertFalse(up.follow)
    assertEquals(FluidFollowAction.None, up.action)
  }

  @Test fun onlyApproachingTheBottomReattaches() {
    fun step(direction: Int, following: Boolean = false, moving: Boolean = false, added: Boolean = false) =
      FluidFollowRule.observe(following, moving, direction, 4, added, grew = true, revealed = false, slackPx = 96)
    assertFalse(step(-1, following = true).follow)
    assertFalse(step(-1, following = true, moving = true, added = true).follow)
    assertFalse(step(-1).follow)
    assertFalse(step(0).follow)
    assertTrue(step(1).follow)
    assertEquals(FluidFollowAction.None, step(1).action)
  }

  @Test fun newQuestionAndGrowth() {
    val reveal = FluidFollowRule.decide(false, false, null, true, true, true, 96)
    assertTrue(reveal.follow)
    assertEquals(FluidFollowAction.ScrollToEnd, reveal.action)
    assertEquals(FluidFollowAction.None, FluidFollowRule.decide(true, false, 0, false, false, false, 96).action)
    assertEquals(FluidFollowAction.ChaseGrowth, FluidFollowRule.decide(true, false, 1, false, true, false, 96).action)
  }

  @Test fun originalSevenArgumentsStillMeasureProximityOnly() {
    var legacy = true
    for (distance in listOf(4, 8, 12, 16)) {
      legacy = FluidFollowRule.decide(legacy, true, distance, false, false, false, 96).follow
      assertTrue(legacy)
    }
    assertTrue(FluidFollowRule.decide(false, true, 40, false, false, false, 96).follow)
    assertTrue(FluidFollowRule.decide(false, false, 30, false, false, false, 96).follow)
    assertFalse(FluidFollowRule.decide(false, false, null, false, false, false, 96).follow)
  }
}

package dev.antigravity.fluidengine.ui.fluid.toolbar

import dev.antigravity.fluidengine.ui.fluid.FluidComposerSlots
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidSearchTrailing
import org.junit.Assert.assertEquals
import org.junit.Test

class R38P70CommandTargetsTest {
  @Test fun slotAndKeyHaveSeparateRoomOnlyInTheExpandedField() {
    val slots = FluidComposerSlots(trailing = FluidSearchTrailing.voice({}))
    val before = FluidSearchSpec.assistant("", {}, onAsk = {}, composer = slots)
    val after = before.copy(composer = slots.copy(beforeTrailing = {}))
    val expanded = ToolbarSearch(after, FluidToolbarBar.Bottom, true)
      .layout(FluidToolbarModel(emptyList()), 360f, fluidBottomBarMetrics())
    fun targets(spec: FluidSearchSpec, pose: ToolbarSearchPose) =
      toolbarSearchCommandTargets(spec, pose, toolbarSearchKeyFace(spec), freeEndDp = 0f)
    val old = targets(before, expanded)
    val current = targets(after, expanded)
    assertEquals(old.key, current.key)
    assertEquals(48f + checkNotNull(current.key).start.value, current.widthDp - old.widthDp, 0f)
    assertEquals(ToolbarSearchCommandTargets(), targets(after, expanded.copy(compact = true)))
    assertEquals(ToolbarSearchCommandTargets(), targets(after, expanded.copy(hidden = true)))
  }
}

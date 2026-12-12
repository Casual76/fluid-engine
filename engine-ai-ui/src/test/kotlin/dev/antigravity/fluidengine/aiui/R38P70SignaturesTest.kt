package dev.antigravity.fluidengine.aiui

import androidx.compose.runtime.Composer
import dev.antigravity.fluidengine.ui.fluid.FluidComposerHalo
import dev.antigravity.fluidengine.ui.fluid.FluidComposerSlots
import dev.antigravity.fluidengine.ui.fluid.FluidSearchExpansion
import dev.antigravity.fluidengine.ui.fluid.FluidSearchTrailing
import org.junit.Assert.assertEquals
import org.junit.Test

class R38P70SignaturesTest {
  @Test fun slotsKeepKotlinDefaultsAndComponents() {
    val slots = FluidComposerSlots::class.java
    val slot = Function2::class.java
    val old = arrayOf(slot, slot, FluidSearchTrailing::class.java, slot, FluidComposerHalo::class.java)
    slots.getConstructor()
    slots.getConstructor(*old)
    slots.getConstructor(*old, Integer.TYPE, Class.forName("kotlin.jvm.internal.DefaultConstructorMarker"))
    slots.getMethod("copy", *old)
    slots.getMethod("copy\$default", slots, *old, Integer.TYPE, Any::class.java)
    old.forEachIndexed { index, type -> assertEquals(type, slots.getMethod("component${index + 1}").returnType) }
    assertEquals(slot, slots.getMethod("getBeforeTrailing").returnType)
  }

  @Test fun assistantFieldKeepsTheOldComposeEntry() {
    val methods = Class.forName("dev.antigravity.fluidengine.aiui.chat.FluidComposerInFieldKt").methods
      .filter { it.name == "fluidAssistantField" }
    val old = methods.single { it.parameterCount == 31 }.parameterTypes.toList()
    assertEquals(FluidSearchExpansion::class.java, old[25])
    assertEquals(Composer::class.java, old[26])
    assertEquals(old.take(26) + Function2::class.java + old.drop(26), methods.single { it.parameterCount == 32 }.parameterTypes.toList())
  }
}

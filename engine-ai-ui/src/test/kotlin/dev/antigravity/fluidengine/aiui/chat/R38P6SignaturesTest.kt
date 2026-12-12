package dev.antigravity.fluidengine.aiui.chat

import org.junit.Assert.*
import org.junit.Test

class R38P6SignaturesTest {
  @Test fun optionsAndStyles() {
    val style = dev.antigravity.fluidengine.ui.fluid.FluidMarkdownStyle::class.java
    assertTrue(style.constructors.map { it.parameterCount }.containsAll(listOf(13, 14)))
    assertTrue(style.methods.any { it.name == "copy-JDU98LI" && it.parameterCount == 12 })
    assertTrue(style.methods.any { it.name == "copy-JDU98LI\$default" && it.parameterCount == 15 })
    val options = dev.antigravity.fluidengine.ui.fluid.FluidMarkdownOptions::class.java
    val current = dev.antigravity.fluidengine.ui.fluid.FluidMarkdownOptions(links = false)
    for (count in 2..3) {
      assertTrue(options.constructors.any { it.parameterCount == count })
      assertTrue(options.methods.any { it.name == "copy\$default" && it.parameterCount == count + 3 })
      val copy = options.methods.single { it.name == "copy" && it.parameterCount == count }
      val args = listOf(false, " ", emptySet<String>()).take(count)
      val result = copy.invoke(current, *args.toTypedArray()) as dev.antigravity.fluidengine.ui.fluid.FluidMarkdownOptions
      assertFalse(result.links)
    }
    for (n in 1..12) assertTrue(style.methods.any { it.name.substringBefore('-') == "component$n" && it.parameterCount == 0 })
    for (n in 1..3) assertNotNull(options.getMethod("component$n"))
    val card = dev.antigravity.fluidengine.aiui.overlay.FluidAssistantCardOptions::class.java
    assertTrue(card.constructors.map { it.parameterCount }.containsAll(listOf(8, 9)))
  }

  @Test fun oldAndNew() {
    val root = "dev.antigravity.fluidengine.aiui."
    fun check(file: String, name: String, params: Int) {
      val methods = Class.forName(root + file + "Kt").declaredMethods.filter { it.name.substringBefore('-') == name }
      val old = methods.single { it.parameterTypes.indexOfFirst { p -> p.name == "androidx.compose.runtime.Composer" } == params }
      val current = methods.single { !it.isSynthetic && it != old }
      // Le due funzioni dell'overlay devono essere visibili anche al compilatore Kotlin.
      assertEquals(name, !file.startsWith("overlay."), old.isSynthetic)
      assertEquals(name, old.parameterTypes.take(params), current.parameterTypes.take(params))
    }
    check("chat.FluidChatBubbles", "FluidUserBubble", 11)
    check("chat.FluidChatBubbles", "FluidQueuedBubble", 5)
    check("chat.FluidChatBubbles", "FluidAssistantBubble", 24)
    check("chat.FluidChatBubbles", "FluidLiveBubble", 11)
    check("overlay.FluidAssistantCard", "FluidAssistantCard", 18)
    check("overlay.FluidAssistantDock", "FluidAssistantDock", 14)
  }
}

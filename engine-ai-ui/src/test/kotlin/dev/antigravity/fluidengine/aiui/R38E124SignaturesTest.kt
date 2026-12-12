package dev.antigravity.fluidengine.aiui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.State
import dev.antigravity.fluidengine.aiui.aria.FluidAriaState
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaTurn
import dev.antigravity.fluidengine.aiui.chat.FluidChatScroll
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class R38E124SignaturesTest {
  private val turn = FluidAskAriaTurn::class.java
  private val string = String::class.java
  private val bool = java.lang.Boolean.TYPE
  private val int = Integer.TYPE
  private val old = arrayOf(string, string, FluidAriaState::class.java, string, string, List::class.java,
    java.lang.Long::class.java, List::class.java, string, bool)

  @Test fun oldConstructorCopyAndDestructuring() {
    turn.getConstructor(*old)
    turn.getConstructor(*old, int, Class.forName("kotlin.jvm.internal.DefaultConstructorMarker"))
    turn.getMethod("copy", *old)
    turn.getMethod("copy\$default", turn, *old, int, Any::class.java)
    old.forEachIndexed { index, type -> assertEquals(type, turn.getMethod("component${index + 1}").returnType) }
    assertEquals(listOf("Idle", "Listening", "Thinking", "UsingTools", "Answering", "Done", "Error"), FluidAriaState.entries.map { it.name })
  }

  @Test fun oneTurnAndConversationHaveTheSameOtherParameters() {
    val methods = Class.forName("dev.antigravity.fluidengine.aiui.aria.FluidAskAriaKt").declaredMethods
    val original = methods.single { it.name == "FluidAskAria-aHbQDrY" && it.parameterCount == 30 && it.parameterTypes[2] == turn }
    val expected = original.parameterTypes.clone()
    expected[2] = List::class.java
    assertTrue(methods.any { it.name.startsWith("FluidAskAria-") && it.parameterTypes.contentEquals(expected) })
    assertEquals(bool, turn.getMethod("getQueued").returnType)
    Class.forName("dev.antigravity.fluidengine.aiui.aria.FluidAriaMarkKt").declaredMethods.single {
      it.name == "FluidAriaMark-dsL6K2w" && it.parameterCount == 12
    }
  }

  @Test fun chatScrollOldAndNewEntries() {
    val scroll = FluidChatScroll::class.java
    scroll.getConstructor(LazyListState::class.java, bool, bool)
    scroll.getMethod("getFollow")
    scroll.getMethod("setFollow", bool)
    scroll.getMethod("revealLatest")
    scroll.getMethod("revealTurn", Any::class.java)
    assertEquals(1, scroll.methods.count { it.name == "revealLatest" })
    scroll.getMethod("jumpToEndAndFollow")
    assertEquals(State::class.java, scroll.getMethod("getFollowing").returnType)
  }
}

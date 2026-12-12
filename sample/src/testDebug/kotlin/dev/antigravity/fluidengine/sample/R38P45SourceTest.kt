package dev.antigravity.fluidengine.sample

import androidx.compose.foundation.lazy.LazyListState
import dev.antigravity.fluidengine.aiui.chat.FluidChatScroll
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** L'app deve poter inferire il tipo del riferimento, come prima della R38. */
class R38P45SourceTest {
  @Test fun oldReferenceWithoutAnExpectedType() {
    val scroll = FluidChatScroll(LazyListState(), positioned = true, follow = false)
    val send = scroll::revealLatest
    send()
    assertTrue(scroll.following.value)
    assertEquals(1, scroll.reveals)
  }
}

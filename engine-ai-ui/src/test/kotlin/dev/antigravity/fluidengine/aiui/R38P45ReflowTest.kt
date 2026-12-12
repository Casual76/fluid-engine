package dev.antigravity.fluidengine.aiui

import android.os.Looper
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.chat.FluidChatScroll
import dev.antigravity.fluidengine.aiui.chat.FluidFollowBottom
import dev.antigravity.fluidengine.aiui.chat.distanceToEnd
import dev.antigravity.fluidengine.aiui.chat.fluidChatTurn
import dev.antigravity.fluidengine.aiui.chat.rememberFluidChatScroll
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import java.time.Duration
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Il renderer nativo misura le vere righe della domanda al cambio della finestra. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h640dp-xhdpi")
class R38P45ReflowTest {
  @get:Rule val compose = createComposeRule()
  private var registry by mutableStateOf(SaveableStateRegistry(null) { true })
  private var mounted by mutableStateOf(true)
  private var width by mutableIntStateOf(340)
  private var height by mutableIntStateOf(0)
  private var lines = 0
  private lateinit var scroll: FluidChatScroll
  private val list get() = scroll.list

  private fun tick(count: Int) {
    repeat(count) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun exercise(reduced: Boolean, restore: Boolean, simultaneous: Boolean = false, paragraph: Boolean = false) {
    compose.mainClock.autoAdvance = false
    val question = "Questa è una domanda lunga. ".repeat(32)
    var answer by mutableStateOf("")
    compose.setContent {
      CompositionLocalProvider(
        LocalFluidMotionPolicy provides FluidMotionPolicy(if (reduced) 0f else 1f),
        LocalSaveableStateRegistry provides registry,
      ) {
        if (mounted) {
          scroll = rememberFluidChatScroll("chat")
          LazyColumn(Modifier.width(width.dp).height(400.dp), state = list,
            contentPadding = PaddingValues(bottom = 120.dp)) {
            items(39, key = { it }) { Spacer(Modifier.height(48.dp)) }
            fluidChatTurn(scroll, "q") {
              Text(question, onTextLayout = { lines = it.lineCount })
              if (answer.isNotEmpty()) Text(answer)
              Spacer(Modifier.height(height.dp))
            }
          }
          FluidFollowBottom(scroll)
        }
      }
    }
    tick(10)
    scroll.revealTurn("q")
    tick(90)
    val original = lines
    assertTrue(list.distanceToEnd()!! > 0)
    assertEquals(0, list.firstVisibleItemScrollOffset)
    if (restore) {
      val saved = registry.performSave()
      mounted = false
      tick(4)
      registry = SaveableStateRegistry(saved) { true }
    }
    width = 240
    if (simultaneous) height += 40
    mounted = true
    tick(90)
    assertTrue(lines > original)
    assertEquals(39, list.firstVisibleItemIndex)
    assertEquals(0, list.firstVisibleItemScrollOffset)
    assertTrue(scroll.follow)
    if (paragraph) answer = "Testo nuovo alla stessa larghezza. ".repeat(6) else height += 50
    tick(20)
    assertEquals(0, list.distanceToEnd())
  }

  @Test fun normal() = exercise(false, false)
  @Test fun reduced() = exercise(true, false)
  @Test fun afterRestore() = exercise(false, true)
  @Test fun afterRestoreReduced() = exercise(true, true)
  @Test fun firstMeasureAtNewWidthTakesPrecedence() = exercise(false, false, simultaneous = true)
  @Test fun newParagraphAfterRestoreAtStableWidth() = exercise(false, true, paragraph = true)
}

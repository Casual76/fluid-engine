package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.chat.FluidChatScroll
import dev.antigravity.fluidengine.aiui.chat.FluidFollowBottom
import dev.antigravity.fluidengine.aiui.chat.distanceToEnd
import dev.antigravity.fluidengine.aiui.chat.fluidChatTurn
import dev.antigravity.fluidengine.aiui.chat.rememberFluidChatScroll
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** La stessa posizione può essere chiesta a partire dalla riga precedente, anche mentre si accorcia. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h640dp-xhdpi")
class R38P45NormalizedPositionTest {
  @get:Rule val ui = createComposeRule()
  private var registry by mutableStateOf(SaveableStateRegistry(null) { true })
  private var mounted by mutableStateOf(true)
  private var growth by mutableIntStateOf(0)
  private var previous by mutableIntStateOf(48)
  private var shiftAt: Int? = null
  private var consumed = 0f
  private lateinit var chat: FluidChatScroll
  private val list get() = chat.list
  private val position get() = list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset
  private val next get() = list.layoutInfo.visibleItemsInfo.single { it.key == "next" }

  private fun advance(count: Int) {
    repeat(count) {
      Snapshot.sendApplyNotifications()
      ui.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun settle() {
    advance(18)
    ui.waitForIdle()
    advance(16)
  }

  private fun mount(screen: Boolean, reduced: Boolean, distance: Int, spacing: Int, tall: Boolean, multiple: Boolean = false) {
    ui.mainClock.autoAdvance = false
    ui.setContent {
      FluidTheme(settings = EngineSettings()) {
        CompositionLocalProvider(
          LocalFluidMotionPolicy provides FluidMotionPolicy(if (reduced) 0f else 1f),
          LocalSaveableStateRegistry provides registry,
        ) {
          if (mounted) {
            val scroll = rememberFluidChatScroll("righe")
            SideEffect { chat = scroll }
            val rows: LazyListScope.() -> Unit = {
              val origin = if (multiple) 37 else 39
              items(origin, key = { it }) { Spacer(Modifier.height(48.dp)) }
              item(key = origin) { Spacer(Modifier.height(previous.dp)) }
              if (multiple) {
                item(key = 38) { Spacer(Modifier.height(69.dp)) }
                item(key = 39) { Spacer(Modifier.height(53.dp)) }
              }
              fluidChatTurn(scroll, "next") {
                val base = if (tall) 880f else (if (screen) 530 else 340) + distance / 2f
                Spacer(Modifier.height((base + growth).dp))
              }
            }
            if (screen) {
              FluidScreen(title = "Aria", listState = scroll.list, toolbar = { title(FluidToolbarTitleMode.Inline) },
                modifier = Modifier.height(640.dp), extraBottomPadding = 36.dp, content = rows)
            } else {
              LazyColumn(Modifier.height(392.dp), state = scroll.list, contentPadding = PaddingValues(top = 16.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(spacing.dp), content = rows)
            }
            LaunchedEffect(scroll) {
              snapshotFlow { scroll.list.layoutInfo.visibleItemsInfo.lastOrNull()?.offset }.collect { y ->
                if (shiftAt != null && y == shiftAt) {
                  shiftAt = null
                  consumed = scroll.list.dispatchRawDelta(8f)
                }
              }
            }
            FluidFollowBottom(scroll)
          }
        }
      }
    }
    settle()
    assertEquals(0, list.distanceToEnd())
  }

  private fun checkPosition(
    screen: Boolean, reduced: Boolean = false, shrink: Boolean = false, distance: Int = 31,
    past: Int = 0, spacing: Int = 0, move: Boolean = false, tall: Boolean = false,
  ) {
    if (shrink) previous = 90
    mount(screen, reduced, distance, spacing, tall)
    val target = position.second - distance + past
    assertEquals(-60f, list.dispatchRawDelta(-60f), .1f)
    settle()
    assertFalse(chat.following.value)
    assertEquals(60, list.distanceToEnd())
    val step = 96 + list.layoutInfo.mainAxisItemSpacing
    if (shrink) {
      assertEquals(180, list.layoutInfo.visibleItemsInfo.single { it.key == 39 }.size)
      previous = 48
    }
    if (move) shiftAt = -target
    chat.requestReadingPosition(39, step + target)
    assertFalse(chat.following.value)
    settle()
    val delta = if (move) 8 else 0
    assertEquals(delta.toFloat(), consumed, .1f)
    assertEquals(-target - delta, next.offset)
    assertEquals(distance - past - delta, list.distanceToEnd())
    if (target >= 0) assertEquals(40 to target + delta, position)
    val bundle = registry.performSave()
    val row = bundle.values.flatten().filterIsInstance<List<*>>().single { it.getOrNull(8) == "righe" }
    assertEquals("seguito dopo la misura di ${step + target} px", move, chat.following.value)
    assertEquals(if (move) 1 else 0, row[3])
    if (!move) assertEquals(if (past < 0) 39 else "next", row.last())
    mounted = false
    advance(6)
    registry = SaveableStateRegistry(bundle) { true }
    mounted = true
    settle()
    growth = 90
    advance(100)
    settle()
    assertEquals(move, chat.following.value)
    if (!move) assertEquals(-target, next.offset)
    assertEquals(if (move) 0 else distance - past + 180, list.distanceToEnd())
  }

  @Test fun listStep() = checkPosition(false)
  @Test fun screenStep() = checkPosition(true)
  @Test fun listAtEnd() = checkPosition(false, reduced = true, distance = 0)
  @Test fun screenAtEnd() = checkPosition(true, reduced = true, distance = 0)
  @Test fun shorterListRow() = checkPosition(false, shrink = true)
  @Test fun shorterScreenRow() = checkPosition(true, shrink = true)
  @Test fun beforeStep() = checkPosition(false, past = -1, spacing = 11)
  @Test fun afterStep() = checkPosition(false, past = 1, spacing = 11)
  @Test fun beforeScreenStep() = checkPosition(true, past = -1)
  @Test fun afterScreenStep() = checkPosition(true, past = 1)
  @Test fun tallList() = checkPosition(false, tall = true)
  @Test fun tallScreen() = checkPosition(true, tall = true)
  @Test fun moveAfterMeasurement() = checkPosition(false, move = true)
  @Test fun moveAfterScreenMeasurement() = checkPosition(true, move = true)
  @Test fun moveInTallList() = checkPosition(false, move = true, tall = true)
  @Test fun moveInTallScreen() = checkPosition(true, move = true, tall = true)

  private enum class Last { Reading, End, ReplaceEnd, Delta }

  private fun sameCoordinates(
    screen: Boolean, multiple: Boolean = false, inset: Int = 0, gap: Int = 31, reduced: Boolean = false,
    last: Last = Last.Reading, restore: Boolean = false, direct: Boolean = false,
  ) {
    val startHeight = if (multiple) 340 else 90
    val finalHeight = if (multiple) 31 else 48
    val startIndex = if (multiple) 37 else 39
    previous = startHeight
    mount(screen, reduced, gap + inset, if (multiple) 11 else 0, tall = false, multiple = multiple)
    val spacing = list.layoutInfo.mainAxisItemSpacing
    val offset = 2 * finalHeight + spacing + inset + if (multiple) 2 * (69 + 53 + spacing) else 0
    val undo = 2 * (startHeight - finalHeight) + gap
    assertEquals(-undo.toFloat(), list.dispatchRawDelta(-undo.toFloat()), .1f)
    settle()
    assertEquals(startIndex to offset, position)
    assertEquals(2 * startHeight, list.layoutInfo.visibleItemsInfo.single { it.index == startIndex }.size)
    assertFalse(chat.following.value)
    previous = finalHeight
    if (last == Last.Delta) shiftAt = -inset
    if (last == Last.ReplaceEnd) chat.jumpToEndAndFollow()
    if (direct) chat.requestReadingPosition(40, inset) else chat.requestReadingPosition(startIndex, offset)
    assertFalse(chat.following.value)
    if (last == Last.End) chat.jumpToEndAndFollow()
    settle()
    advance(160)
    val following = last == Last.End || last == Last.Delta
    val after = inset + when (last) {
      Last.End -> gap
      Last.Delta -> 8
      else -> 0
    }
    if (last == Last.Delta) assertEquals(8f, consumed, .1f)
    assertFalse(list.isScrollInProgress)
    assertEquals(40 to after, position)
    assertEquals(-after, next.offset)
    assertEquals(gap + inset - after, list.distanceToEnd())
    assertEquals(following, chat.following.value)
    if (restore) {
      val bundle = registry.performSave()
      val row = bundle.values.flatten().filterIsInstance<List<*>>().single { it.getOrNull(8) == "righe" }
      assertEquals(if (following) 1 else 0, row[3])
      if (!following) assertEquals("next", row.last())
      mounted = false
      advance(6)
      registry = SaveableStateRegistry(bundle) { true }
      mounted = true
      settle()
    }
    growth = 90
    advance(140)
    settle()
    assertEquals(following, chat.following.value)
    assertEquals(if (following) 0 else gap + 180, list.distanceToEnd())
    if (!following) assertEquals(40 to inset, position)
  }

  @Test fun coincidentList() = sameCoordinates(false)
  @Test fun coincidentScreen() = sameCoordinates(true, restore = true)
  @Test fun coincidentAtEnd() = sameCoordinates(false, gap = 0, reduced = true, restore = true)
  @Test fun coincidentScreenAtEnd() = sameCoordinates(true, gap = 0, reduced = true)
  @Test fun coincidentThreeRows() = sameCoordinates(false, multiple = true, inset = 83, restore = true)
  @Test fun coincidentThreeRowsScreen() = sameCoordinates(true, multiple = true, inset = 83, reduced = true)
  @Test fun jumpInSameFrame() = sameCoordinates(false, last = Last.End)
  @Test fun jumpAfterDirectRequest() = sameCoordinates(true, direct = true, last = Last.End, reduced = true)
  @Test fun jumpAcrossThreeRows() = sameCoordinates(true, multiple = true, inset = 83, last = Last.End)
  @Test fun readingReplacesJump() = sameCoordinates(false, last = Last.ReplaceEnd, restore = true)
  @Test fun readingReplacesJumpScreen() = sameCoordinates(true, multiple = true, inset = 83, last = Last.ReplaceEnd)
  @Test fun coincidentDelta() = sameCoordinates(false, last = Last.Delta)
  @Test fun coincidentDeltaScreen() = sameCoordinates(true, multiple = true, inset = 83, last = Last.Delta)
}

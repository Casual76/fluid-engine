package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.chat.FluidChatScroll
import dev.antigravity.fluidengine.aiui.chat.FluidFollowBottom
import dev.antigravity.fluidengine.aiui.chat.distanceToEnd
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** La scena xxhdpi con uno slot dopo la risposta e le risalite anche senza DragInteraction. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w360dp-h640dp-xxhdpi")
class R38P67FollowInputTest {
  @get:Rule val compose = createComposeRule()
  private val scroll = FluidChatScroll(LazyListState(34, 0), positioned = true, follow = false)
  private val list = scroll.list
  private val reduced = mutableStateOf(false)
  private val appended = mutableStateOf(false)
  private val height = mutableIntStateOf(80)
  private val place get() = list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset

  private fun advance(frames: Int) {
    repeat(frames) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun start(frames: Int = 90) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      LazyColumn(Modifier.height(480.dp).testTag("chat"), state = list, contentPadding = PaddingValues(bottom = 180.dp)) {
        items(40) { Spacer(Modifier.height(48.dp)) }
        item(key = "answer") { Spacer(Modifier.height(height.intValue.dp)) }
        item(key = "keyboard") { Spacer(Modifier.height(24.dp)) }
        if (appended.value) item(key = "next") { Spacer(Modifier.height(160.dp)) }
      }
      CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(if (reduced.value) 0f else 1f)) {
        FluidFollowBottom(scroll)
      }
    }
    advance(6)
    scroll.revealLatest()
    advance(frames)
  }

  @Test fun keyboardAndGrowthFiveFramesLater() {
    start(5)
    assertTrue(list.isScrollInProgress)
    height.intValue += 80
    advance(2)
    assertTrue(list.isScrollInProgress)
    advance(90)
    assertFalse(list.isScrollInProgress)
    assertTrue(scroll.follow)
    assertEquals(0, list.distanceToEnd())
  }

  private fun staysUntilNextQuestion(before: Pair<Int, Int>) {
    advance(80)
    assertEquals(before, place)
    assertFalse(scroll.follow)
    height.intValue += 80
    advance(60)
    assertEquals(before, place)
    scroll.revealLatest()
    advance(120)
    assertTrue(scroll.follow)
    assertEquals(0, list.distanceToEnd())
  }

  @Test fun slowDragFromEnd() {
    start()
    compose.onNodeWithTag("chat").performTouchInput {
      swipe(center, center + Offset(0f, 450f), durationMillis = 900)
    }
    advance(50)
    assertTrue(list.canScrollForward)
    staysUntilNextQuestion(place)
  }

  @Test fun accessibilityScrollToIndexTen() {
    start()
    compose.onNodeWithTag("chat").performScrollToIndex(10)
    advance(60)
    assertEquals(10, list.firstVisibleItemIndex)
    staysUntilNextQuestion(place)
  }

  @Test fun rawDeltaWithoutDrag() {
    start()
    assertEquals(-270f, list.dispatchRawDelta(-270f), 1f)
    staysUntilNextQuestion(place)
  }

  @Test fun rawDeltaDuringAnimationWinsToo() {
    start(5)
    assertTrue(list.isScrollInProgress)
    list.dispatchRawDelta(-270f)
    staysUntilNextQuestion(place)
  }

  @Test fun readerWinsBeforeLastItemIsVisible() {
    start()
    compose.onNodeWithTag("chat").performScrollToIndex(10)
    advance(8)
    scroll.revealLatest()
    advance(3)
    assertTrue(list.isScrollInProgress)
    assertEquals(null, list.distanceToEnd())
    assertEquals(-270f, list.dispatchRawDelta(-270f), 1f)
    staysUntilNextQuestion(place)
  }

  @Test fun readerWinsWhenTheTargetChanges() {
    start(5)
    appended.value = true
    advance(3)
    assertTrue(list.isScrollInProgress)
    assertEquals(-270f, list.dispatchRawDelta(-270f), 1f)
    staysUntilNextQuestion(place)
  }

  @Test fun switchingMotionDuringTravelAndWhenDetached() {
    start(5)
    assertTrue(list.isScrollInProgress)
    reduced.value = true
    advance(5)
    assertEquals(0, list.distanceToEnd())
    assertFalse(list.isScrollInProgress)
    list.dispatchRawDelta(-270f)
    val stopped = place
    advance(4)
    reduced.value = false
    advance(12)
    assertFalse(scroll.follow)
    assertEquals(stopped, place)
    scroll.revealLatest()
    advance(5)
    list.dispatchRawDelta(-120f)
    reduced.value = true
    staysUntilNextQuestion(place)
  }
}

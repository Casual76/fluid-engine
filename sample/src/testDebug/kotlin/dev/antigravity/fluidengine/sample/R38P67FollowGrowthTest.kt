package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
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

/** P-67. Stesso ultimo messaggio, stessa tastiera e stessa richiesta di scendere. Varia solo quando cresce. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w360dp-h640dp-xhdpi")
class R38P67FollowGrowthTest {
  @get:Rule val compose = createComposeRule()

  private val scroll = FluidChatScroll(LazyListState(34, 0), positioned = true, follow = false)
  private val extra = mutableIntStateOf(0)

  private fun advance(frames: Int) {
    repeat(frames) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun start(reduced: Boolean = false) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(if (reduced) 0f else 1f)) {
        LazyColumn(Modifier.height(400.dp).testTag("chat"), state = scroll.list, contentPadding = PaddingValues(bottom = 120.dp)) {
          items(39) { Spacer(Modifier.height(48.dp)) }
          item(key = "answer") { Spacer(Modifier.height((160 + extra.intValue).dp)) }
        }
        FluidFollowBottom(scroll)
      }
    }
    advance(6)
    // Cinque righe da 48 dp, la risposta da 160 dp e il margine da 120 dp. Mancano 120 dp.
    assertEquals(40, scroll.list.layoutInfo.totalItemsCount)
    assertEquals(240, scroll.list.distanceToEnd())
    assertFalse(scroll.follow)
    scroll.revealLatest()
  }

  private fun checkEnd() {
    advance(90)
    val list = scroll.list
    assertEquals(40, list.layoutInfo.totalItemsCount)
    assertEquals((160 + extra.intValue) * 2, list.layoutInfo.visibleItemsInfo.last().size)
    assertFalse(list.isScrollInProgress)
    assertTrue("Il seguito si è spento senza gesti", scroll.follow)
    assertEquals("Ultimo messaggio fuori vista con seguito attivo", 0, list.distanceToEnd())
  }

  @Test fun noGrowth() {
    start()
    checkEnd()
  }

  @Test fun growthAfterArrival() {
    start()
    checkEnd()
    extra.intValue = 110
    checkEnd()
  }

  @Test fun growthWithReducedMotion() {
    start(reduced = true)
    advance(4)
    assertEquals(0, scroll.list.distanceToEnd())
    extra.intValue = 110
    checkEnd()
  }

  private fun startAndReachMidScroll() {
    start()
    repeat(20) {
      advance(1)
      val distance = scroll.list.distanceToEnd()
      if (scroll.list.isScrollInProgress && distance != null && distance in 1..239) return
    }
    throw AssertionError("Manca il fotogramma intermedio della corsa")
  }

  private fun growDuringScroll(dp: Int) {
    startAndReachMidScroll()
    extra.intValue = dp
    advance(2)
    assertTrue("La crescita deve avvenire durante la corsa", scroll.list.isScrollInProgress)
    assertEquals((160 + dp) * 2, scroll.list.layoutInfo.visibleItemsInfo.last().size)
  }

  @Test fun sameItemGrowsDuringAnimatedScroll() {
    growDuringScroll(110)
    checkEnd()
  }

  // La distanza finale può essere identica al campione già emesso da snapshotFlow.
  @Test fun sameDistanceBeforeAndAfterAnimation() {
    growDuringScroll(120)
    checkEnd()
  }

  @Test fun dragDuringAnimationKeepsTheReadersPlace() {
    growDuringScroll(110)
    val list = compose.onNodeWithTag("chat")
    list.performTouchInput {
      down(center)
      repeat(6) { moveBy(Offset(0f, 30f)) }
    }
    advance(5)
    list.performTouchInput { cancel() }
    advance(30)
    assertFalse(scroll.list.isScrollInProgress)
    assertFalse("Il dito deve staccare il seguito", scroll.follow)
    val before = scroll.list.firstVisibleItemIndex to scroll.list.firstVisibleItemScrollOffset
    extra.intValue += 50
    advance(45)
    assertFalse(scroll.follow)
    assertEquals(before, scroll.list.firstVisibleItemIndex to scroll.list.firstVisibleItemScrollOffset)
    scroll.revealLatest()
    checkEnd()
  }
}

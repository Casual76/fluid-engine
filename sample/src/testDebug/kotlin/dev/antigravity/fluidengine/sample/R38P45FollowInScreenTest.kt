package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w360dp-h640dp-xhdpi")
class R38P45FollowInScreenTest {
  @get:Rule val compose = createComposeRule()
  private var registry by mutableStateOf(SaveableStateRegistry(null) { true })
  private var mounted by mutableStateOf(true)
  private var margin by mutableIntStateOf(120)
  private var viewport by mutableIntStateOf(640)
  private var questionHeight by mutableIntStateOf(48)
  private var height by mutableIntStateOf(40)
  private var history by mutableIntStateOf(0)
  private var conversation by mutableStateOf("pagina")
  private var question by mutableIntStateOf(1)
  private lateinit var scroll: FluidChatScroll
  private val list get() = scroll.list
  private val place get() = list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset
  private var following = false
  private var slop = 0f
  private var onRestore: ((FluidChatScroll) -> Unit)? = null
  private var remapAfterFollow = false
  private var loading by mutableStateOf(false)
  private var lines = 0
  private var followMounted by mutableStateOf(true)
  private var remap: Remap? = null
  private var onMeasured: ((FluidChatScroll, Remap) -> Unit)? = null
  private var coincident = false
  private var legacyReader = false
  private enum class Remap { Before, After, Placed }

  private fun remap(chat: FluidChatScroll, phase: Remap) {
    if (chat.list.layoutInfo.totalItemsCount > 0) onMeasured?.invoke(chat, phase)
    if (remap != phase || chat.list.layoutInfo.totalItemsCount == 0) return
    remap = null
    chat.list.requestScrollToItem(9 + history, 72)
    assertEquals(72, chat.list.firstVisibleItemScrollOffset)
  }

  private fun advance(frames: Int) {
    repeat(frames) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun start(reduced: Boolean = false, lazy: Boolean = false, tallRow: Boolean = false, native: Boolean = false) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        CompositionLocalProvider(
          LocalFluidMotionPolicy provides FluidMotionPolicy(if (reduced) 0f else 1f),
          LocalSaveableStateRegistry provides registry,
        ) {
          if (mounted) {
            slop = LocalViewConfiguration.current.touchSlop
            val chat = rememberFluidChatScroll(conversation)
            val observed = chat.following.value
            SideEffect {
              scroll = chat
              following = observed
              onRestore?.let { onRestore = null; it(chat) }
            }
            val ready = !loading
            val messages: LazyListScope.() -> Unit = content@{
              if (!ready) return@content
              items(history, key = { "pre$it" }) { Spacer(Modifier.height(48.dp)) }
              items(40, key = { it }) { i ->
                when {
                  i == 9 && native -> Text("Questa è una risposta lunga. ".repeat(48), onTextLayout = { lines = it.lineCount })
                  i == 9 && tallRow -> Spacer(Modifier.height(350.dp))
                  coincident && i == 7 -> Spacer(Modifier.height(if (lazy) 61.dp else 35.dp))
                  coincident && i == 8 -> Spacer(Modifier.height(if (lazy) 61.dp else 45.dp))
                  else -> Spacer(Modifier.height(48.dp))
                }
              }
              for (i in 1 until question) fluidChatTurn(chat, key = "q$i") { Spacer(Modifier.height(88.dp)) }
              fluidChatTurn(chat, key = "q$question") {
                Spacer(Modifier.height(questionHeight.dp).testTag("question"))
                Spacer(Modifier.height(height.dp).testTag("answer"))
              }
            }
            val container = Modifier.onGloballyPositioned { remap(chat, Remap.Placed) }
            if (lazy) {
              LazyColumn(container.height(400.dp).testTag("chat"), state = chat.list, contentPadding = PaddingValues(bottom = margin.dp), content = messages)
            } else {
              FluidScreen(
                title = "Aria", listState = chat.list, toolbar = { title(FluidToolbarTitleMode.Inline) },
                modifier = container.height(viewport.dp), extraBottomPadding = margin.dp,
                overlay = { Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(margin.dp).testTag("overlay")) },
                content = messages,
              )
            }
            LaunchedEffect(chat) { remap(chat, Remap.Before) }
            if (followMounted) FluidFollowBottom(chat)
            LaunchedEffect(chat) { remap(chat, Remap.After) }
            SideEffect {
              if (remapAfterFollow) {
                remapAfterFollow = false
                chat.list.requestScrollToItem(12, 72)
              }
            }
          }
        }
      }
    }
    advance(12)
    assertTrue(scroll.positioned)
    assertTrue(list.layoutInfo.afterContentPadding >= 240)
    assertEquals(0, list.distanceToEnd())
  }

  private fun reveal() = scroll.revealTurn("q$question")

  private fun checkAnchor() {
    val info = list.layoutInfo
    assertEquals(40 + question, info.totalItemsCount)
    assertEquals(0, info.visibleItemsInfo.single { it.key == "q$question" }.offset)
    assertEquals(0, list.distanceToEnd())
    assertTrue(following)
    assertFalse(list.isScrollInProgress)
    val answer = compose.onNodeWithTag("answer").fetchSemanticsNode().boundsInRoot
    val overlay = compose.onNodeWithTag("overlay").fetchSemanticsNode().boundsInRoot
    assertTrue(answer.bottom <= overlay.top)
  }

  private fun restore(whileAway: () -> Unit = {}) {
    val old = scroll
    val snapshot = registry.performSave()
    val saved = if (!legacyReader) snapshot else snapshot.mapValues { (_, values) ->
      values.map { if (it is List<*> && it.size == 11 && it[8] == conversation) it.dropLast(1) else it }
    }
    mounted = false
    advance(3)
    whileAway()
    registry = SaveableStateRegistry(saved) { true }
    mounted = true
    advance(10)
    assertNotSame(old, scroll)
  }

  @Test fun anchorTravelsWithTheSpring() {
    start()
    val initial = list.layoutInfo.visibleItemsInfo.last().offset
    reveal()
    advance(5)
    assertTrue("Con il movimento normale la domanda deve salire con la molla", list.isScrollInProgress)
    assertTrue(list.layoutInfo.visibleItemsInfo.last().offset in 1 until initial)
    height += 80
    advance(90)
    checkAnchor()
  }

  @Test fun shortTurnKeepsItsTopThenFollowsTheOverflow() {
    start()
    reveal()
    advance(90)
    checkAnchor()
    val top = place
    height = 180
    advance(8)
    checkAnchor()
    assertEquals(top, place)
    restore()
    checkAnchor()
    assertEquals(top, place)
    height = 620
    advance(10)
    assertEquals(0, list.distanceToEnd())
    assertTrue(list.firstVisibleItemScrollOffset > 0)
    assertEquals((48 + height) * 2, list.layoutInfo.visibleItemsInfo.last().size)
  }

  @Test fun fourPixelsBeyondTouchSlopOnShortTurn() {
    start()
    reveal()
    advance(90)
    checkAnchor()
    val node = compose.onNode(hasScrollToIndexAction())
    node.performTouchInput {
      down(center)
      moveBy(Offset(0f, slop + 4f))
    }
    advance(5)
    node.performTouchInput { cancel() }
    advance(12)
    assertFalse(following)
    assertEquals(4, list.layoutInfo.visibleItemsInfo.last().offset)
    val stopped = place
    assertEquals(0, list.distanceToEnd())
    restore()
    assertEquals(stopped, place)
    assertFalse(following)
    height = 620
    advance(25)
    assertEquals(stopped, place)
    scroll.jumpToEndAndFollow()
    advance(90)
    assertEquals(0, list.distanceToEnd())
    assertTrue(following)
  }

  @Test fun fourPixelsAndRestoreKeepTheReadersPlace() {
    start()
    height = 620
    advance(16)
    list.dispatchRawDelta(-4f)
    val before = place
    advance(10)
    assertFalse(following)
    assertEquals(before, place)
    restore()
    assertFalse(following)
    assertEquals(before, place)
    height += 40
    advance(15)
    assertEquals(before, place)
    list.dispatchRawDelta(20f)
    advance(4)
    assertTrue(following)
    height += 20
    advance(10)
    assertEquals(0, list.distanceToEnd())
  }

  @Test fun reducedMotionAndNewQuestionFromTheMiddle() {
    start(reduced = true)
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(10)
    advance(15)
    assertFalse(following)
    assertEquals(10, list.firstVisibleItemIndex)
    question++
    reveal()
    advance(4)
    checkAnchor()
    list.dispatchRawDelta(-200f)
    advance(5)
    assertFalse(following)
    assertEquals(0, list.distanceToEnd())
    scroll.jumpToEndAndFollow()
    advance(4)
    checkAnchor()
  }

  @Test fun keyboardAndOverlayResizeWithoutAReader() {
    start()
    reveal()
    advance(80)
    height = 260
    margin = 340
    advance(25)
    assertEquals(0, list.distanceToEnd())
    margin = 120
    advance(25)
    checkAnchor()
    repeat(10) { margin += 18; advance(2) }
    repeat(10) { margin -= 18; advance(2) }
    advance(15)
    checkAnchor()
    margin = 48
    advance(15)
    checkAnchor()
    height += 500
    advance(25)
    assertTrue(following)
    assertEquals(0, list.distanceToEnd())
  }

  @Test fun resizeAndRestoreNeverOverrideTheReader() {
    start(reduced = true)
    reveal()
    advance(10)
    viewport = 480
    advance(8)
    viewport = 640
    advance(8)
    checkAnchor()
    list.dispatchRawDelta(-90f)
    val stopped = place
    advance(5)
    margin = 240
    viewport = 540
    advance(12)
    margin = 120
    viewport = 640
    advance(12)
    assertFalse(following)
    assertEquals(stopped, place)
    restore { height = 800 }
    assertFalse(following)
    assertEquals(stopped, place)
  }

  @Test fun finishAnInterruptedRevealAndFollowGrowthWhileAway() {
    start()
    reveal()
    advance(5)
    assertTrue(list.isScrollInProgress)
    restore()
    advance(70)
    checkAnchor()
    restore { height = 800 }
    advance(75)
    assertEquals(0, list.distanceToEnd())
    assertTrue(following)
  }

  private fun longQuestion(reduced: Boolean) {
    start(reduced)
    questionHeight = 640
    height = 0
    question++
    reveal()
    advance(90)
    assertEquals(0, list.layoutInfo.visibleItemsInfo.last().offset)
    assertTrue(list.distanceToEnd()!! > 0)
    restore()
    assertEquals(0, list.layoutInfo.visibleItemsInfo.last().offset)
    height = 120
    advance(20)
    assertEquals(0, list.distanceToEnd())
    list.dispatchRawDelta(-60f)
    advance(5)
    val reading = place
    questionHeight += 180
    advance(25)
    assertFalse(following)
    assertEquals(reading, place)
    scroll.jumpToEndAndFollow()
    advance(90)
    assertTrue(following)
    assertEquals(0, list.distanceToEnd())
  }

  @Test fun firstShowTheStartOfTheTallQuestion() = longQuestion(false)
  @Test fun firstShowTheStartOfTheTallQuestionWithoutMotion() = longQuestion(true)

  @Test fun restoreDuringApproachAndThenAtAChosenIndex() {
    start()
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(10)
    advance(8)
    question++
    reveal()
    advance(3)
    assertTrue(list.isScrollInProgress)
    assertEquals(null, list.distanceToEnd())
    restore()
    advance(60)
    checkAnchor()
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(10)
    advance(5)
    val reader = place
    restore { height += 440 }
    advance(20)
    assertFalse(following)
    assertEquals(reader, place)
  }

  private fun fromHistory(lazy: Boolean, reduced: Boolean) {
    start(reduced, lazy)
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(7)
    advance(8)
    assertFalse(following)
    assertEquals(null, list.distanceToEnd())
  }

  private fun insertTallQuestion() {
    questionHeight = 640
    height = 0
    question++
  }

  private fun delayed(lazy: Boolean, frames: Int, save: Boolean = false) {
    fromHistory(lazy, reduced = frames == 1)
    scroll.revealTurn("q2")
    advance(frames)
    if (save) {
      assertFalse(list.isScrollInProgress)
      restore()
      val held = place
      repeat(50) {
        advance(1)
        assertFalse(list.isScrollInProgress)
        assertEquals(held, place)
      }
    }
    insertTallQuestion()
    advance(95)
    assertEquals(41 to 0, place)
    assertTrue(following)
    assertFalse(list.isScrollInProgress)
    // La geometria cambia ma la domanda è ancora la stessa, anche attraverso la ricreazione.
    margin += 96
    advance(15)
    assertEquals(41 to 0, place)
    restore { margin -= 56 }
    assertEquals(41 to 0, place)
    height = 220
    advance(20)
    assertEquals(0, list.distanceToEnd())
    margin += 60
    advance(10)
    assertEquals(0, list.distanceToEnd())
    assertTrue(following)
  }

  @Test fun lazyImmediate() = delayed(lazy = true, 0)
  @Test fun screenImmediate() = delayed(lazy = false, 0)
  @Test fun lazyOneFrameReduced() = delayed(lazy = true, 1)
  @Test fun screenOneFrameReduced() = delayed(lazy = false, 1)
  @Test fun lazyFiftyFrames() = delayed(lazy = true, 50)
  @Test fun screenFiftyFrames() = delayed(lazy = false, 50)
  @Test fun lazyRestoreWaitingForKey() = delayed(lazy = true, 70, save = true)
  @Test fun screenRestoreWaitingForKey() = delayed(lazy = false, 70, save = true)

  private fun cancelWaiting(lazy: Boolean) {
    fromHistory(lazy, reduced = true)
    scroll.revealTurn("q2")
    advance(10)
    assertFalse(list.isScrollInProgress)
    assertEquals(-28f, list.dispatchRawDelta(-28f), 1f)
    val held = place
    advance(8)
    assertFalse(following)
    restore()
    insertTallQuestion()
    advance(65)
    assertEquals(held, place)
    assertFalse(following)
    scroll.revealTurn("q3")
    advance(10)
    scroll.revealTurn("q2")
    advance(15)
    assertEquals(41 to 0, place)
    scroll.revealTurn("q4")
    advance(5)
    conversation = "altra"
    advance(12)
    assertEquals(0, list.distanceToEnd())
    assertTrue(following)
  }

  @Test fun lazyCancelAndReplaceWhileWaiting() = cancelWaiting(true)
  @Test fun screenCancelAndReplaceWhileWaiting() = cancelWaiting(false)

  private fun historyChanges(lazy: Boolean) {
    start(lazy = lazy)
    reveal()
    advance(80)
    list.dispatchRawDelta(-28f)
    advance(6)
    assertFalse(following)
    val before = list.layoutInfo.visibleItemsInfo.first()
    for (count in listOf(8, 3, 0, 5)) {
      history = count
      advance(8)
      val first = list.layoutInfo.visibleItemsInfo.first()
      assertEquals(before.key, first.key)
      assertEquals(before.offset, first.offset)
      assertFalse(following)
    }
    val held = place
    height = 800
    advance(25)
    assertEquals(held, place)
    question++
    advance(70)
    assertFalse(following)
    assertEquals(held, place)
    reveal()
    advance(90)
    assertEquals(0, list.layoutInfo.visibleItemsInfo.last().offset)
    assertTrue(following)
  }

  @Test fun lazyPrependAndRemoveKeepTheReader() = historyChanges(true)
  @Test fun screenPrependAndRemoveKeepTheReader() = historyChanges(false)

  @Test fun restoredRequestBelongsToTheConversationThatCreatedIt() {
    fromHistory(lazy = false, reduced = true)
    scroll.revealTurn("q2")
    advance(8)
    restore {
      conversation = "altra"
      // Anche un'altra chat può avere una seconda domanda con la stessa chiave locale.
      insertTallQuestion()
    }
    assertTrue(following)
    assertEquals(0, list.distanceToEnd())
  }

  @Test fun removingAPrefixDoesNotDetachAndAddingOneDoesNotHideARealReverse() {
    history = 8
    start(reduced = true, lazy = true)
    reveal()
    advance(10)
    history = 0
    advance(10)
    assertTrue(following)
    assertEquals(40 to 0, place)
    history = 8
    list.dispatchRawDelta(-20f)
    advance(10)
    assertFalse(following)
    val held = place
    height = 750
    advance(12)
    assertEquals(held, place)
  }

  private fun restoredTop(lazy: Boolean, reduced: Boolean, prefix: Boolean) {
    fromHistory(lazy, reduced)
    insertTallQuestion()
    reveal()
    advance(90)
    assertEquals(41 to 0, place)
    restore {
      if (prefix) history = 16 else {
        question = 1
        questionHeight = 48
        height = 40
      }
    }
    if (!prefix) {
      // restore() ha già lasciato alla sola cronologia dieci fotogrammi.
      advance(5)
      insertTallQuestion()
    }
    advance(90)
    assertTrue(following)
    assertEquals((41 + history) to 0, place)
    assertTrue(list.distanceToEnd()!! > 0)
    assertFalse(list.isScrollInProgress)
    height = 100
    advance(20)
    assertEquals(0, list.distanceToEnd())
  }

  @Test fun lazyReloadHeld() = restoredTop(true, false, false)
  @Test fun lazyReloadHeldReduced() = restoredTop(true, true, false)
  @Test fun screenReloadHeld() = restoredTop(false, false, false)
  @Test fun screenReloadHeldReduced() = restoredTop(false, true, false)
  @Test fun lazyPrependWhileHeldAndAway() = restoredTop(true, false, true)
  @Test fun lazyPrependWhileHeldAndAwayReduced() = restoredTop(true, true, true)
  @Test fun screenPrependWhileHeldAndAway() = restoredTop(false, false, true)
  @Test fun screenPrependWhileHeldAndAwayReduced() = restoredTop(false, true, true)

  @Test fun restoreWaitStopsOnGestureAndDoesNotWakeForTheOldKey() {
    start(reduced = true)
    insertTallQuestion()
    reveal()
    advance(10)
    restore { question = 1; questionHeight = 48; height = 40 }
    val resting = place
    repeat(90) {
      advance(1)
      assertEquals(resting, place)
      assertFalse(list.isScrollInProgress)
    }
    list.dispatchRawDelta(-36f)
    val held = place
    advance(6)
    insertTallQuestion()
    advance(20)
    assertEquals(held, place)
    assertFalse(following)
  }

  @Test fun detachedReaderRestoresByKeyInsideTheVisibleWindow() {
    start()
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(9)
    advance(10)
    list.dispatchRawDelta(12f)
    advance(6)
    val before = list.layoutInfo.visibleItemsInfo.first { it.index == place.first }
    restore { history = 5 }
    val after = list.layoutInfo.visibleItemsInfo.first { it.index == place.first }
    assertFalse(following)
    assertEquals(before.key, after.key)
    assertEquals(before.offset, after.offset)
  }

  @Test fun reloadedGrowthWithAPrefixFollowsTheAnswer() {
    fromHistory(lazy = false, reduced = true)
    insertTallQuestion()
    reveal()
    advance(10)
    restore { history = 16; height = 220 }
    assertTrue(following)
    assertEquals(0, list.distanceToEnd())
  }

  @Test fun explicitEndReplacesRestoredTopBeforeTheTurnArrives() {
    fromHistory(lazy = true, reduced = true)
    insertTallQuestion()
    reveal()
    advance(10)
    restore { question = 1; questionHeight = 48; height = 40 }
    scroll.jumpToEndAndFollow()
    advance(6)
    insertTallQuestion()
    advance(10)
    assertTrue(following)
    assertEquals(0, list.distanceToEnd())
  }

  @Test fun farOutsideTheRestoredWindowTheHostCanRemapWithoutReattaching() {
    start(reduced = true)
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(9)
    advance(8)
    restore { history = 40 }
    assertFalse(following)
    assertEquals(9 to 0, place)
    list.requestScrollToItem(49)
    advance(8)
    assertEquals(9, list.layoutInfo.visibleItemsInfo.first { it.index == 49 }.key)
    assertFalse(following)
  }

  private fun readTallRow(offset: Int, lazy: Boolean, reduced: Boolean, native: Boolean = false) {
    start(reduced, lazy, tallRow = true, native = native)
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(9)
    advance(12)
    assertFalse(following)
    assertEquals(9 to 0, place)
    assertEquals(offset.toFloat(), list.dispatchRawDelta(offset.toFloat()), 1f)
    advance(8)
    assertFalse(following)
    assertEquals(9 to offset, place)
    if (native) assertTrue(lines > 20)
  }

  private fun readAfterPrepend(offset: Int, lazy: Boolean, reduced: Boolean, prefix: Int = 3, native: Boolean = false) {
    readTallRow(offset, lazy, reduced, native)
    val rows = lines
    for (count in listOf(prefix, prefix + 2)) {
      restore { history = count }
      assertEquals(9, list.layoutInfo.visibleItemsInfo.first { it.index == place.first }.key)
      assertEquals(rows, lines)
      assertFalse(following)
      assertEquals((9 + count) to offset, place)
    }
    val held = place
    list.dispatchRawDelta(-16f)
    height += 160
    advance(30)
    assertEquals(held.first to held.second - 16, place)
    assertFalse(following)
  }

  @Test fun smallOffsetLazy() = readAfterPrepend(38, true, true)
  @Test fun smallOffsetScreen() = readAfterPrepend(38, false, false)
  @Test fun justBeforeShortRowBoundary() = readAfterPrepend(95, true, false)
  @Test fun atShortRowBoundary() = readAfterPrepend(96, true, true)
  @Test fun normalizedIndexAlreadyMatches() = readAfterPrepend(148, true, false, prefix = 1)
  @Test fun screenNormalizedIndexAlreadyMatches() = readAfterPrepend(148, false, true, prefix = 1)
  @Test fun tallRowAfterTwoRestores() = readAfterPrepend(148, true, true, prefix = 0)
  @Test fun screenTallRowAfterTwoRestores() = readAfterPrepend(148, false, false, prefix = 0)
  @Test fun throughSeveralShortRows() = readAfterPrepend(412, true, false, prefix = 5)
  @Test fun screenThroughSeveralShortRows() = readAfterPrepend(412, false, true, prefix = 5)

  @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun nativeReaderInLazyColumn() = readAfterPrepend(148, true, false, native = true)

  @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun nativeReaderInFluidScreen() = readAfterPrepend(148, false, true, native = true)

  @Test fun preferExplicitOffsetBeforeTheFirstMeasure() {
    readTallRow(148, lazy = true, reduced = true)
    restore { history = 3; onRestore = { it.list.requestScrollToItem(12, 72) } }
    assertFalse(following)
    assertEquals(12 to 72, place)
  }

  @Test fun explicitOffsetFromLaterSideEffect() {
    readTallRow(148, lazy = true, reduced = true)
    restore { history = 3; remapAfterFollow = true }
    assertFalse(following)
    assertEquals(12 to 72, place)
  }

  @Test fun savedAgainWhileStillLoading() {
    readTallRow(148, lazy = true, reduced = false)
    restore { loading = true }
    advance(80)
    assertEquals(0, list.layoutInfo.totalItemsCount)
    restore { history = 3; loading = false }
    assertEquals(12 to 148, place)
    assertFalse(following)
  }

  @Test fun remapDuringLoading() {
    readTallRow(148, lazy = true, reduced = true)
    restore { loading = true }
    list.requestScrollToItem(12, 72)
    advance(5)
    history = 3
    loading = false
    advance(12)
    assertEquals(12 to 72, place)
    assertFalse(following)
  }

  @Test fun preferNewAccessiblePositionBeforeFollowMounts() {
    readTallRow(148, lazy = true, reduced = true)
    restore { history = 3; followMounted = false }
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(11)
    advance(6)
    assertTrue(list.layoutInfo.visibleItemsInfo.any { it.key == 9 })
    followMounted = true
    advance(12)
    assertEquals(11 to 0, place)
    assertFalse(following)
  }

  @Test fun preferMovementBeforeFollowMounts() {
    readTallRow(148, lazy = true, reduced = false)
    restore { history = 3; followMounted = false }
    list.dispatchRawDelta(-20f)
    advance(4)
    val point = place
    assertTrue(list.layoutInfo.visibleItemsInfo.any { it.key == 9 })
    followMounted = true
    advance(12)
    assertEquals(point, place)
    assertFalse(following)
  }

  @Test fun explicitEndReplacesRestoredReader() {
    readTallRow(148, lazy = false, reduced = true)
    restore { history = 3; onRestore = { it.jumpToEndAndFollow() } }
    assertTrue(following)
    assertEquals(0, list.distanceToEnd())
  }

  @Test fun otherConversationDoesNotRestoreTheReader() {
    readTallRow(148, lazy = false, reduced = false)
    restore { history = 3; conversation = "altra" }
    assertTrue(following)
    assertEquals(0, list.distanceToEnd())
  }

  private fun reload(
    lazy: Boolean, reduced: Boolean, end: Boolean, gap: Int = 5, offset: Int = 148, prefix: Int = 3,
    native: Boolean = false, legacy: Boolean = false, replace: Boolean = false,
  ) {
    readTallRow(offset, lazy, reduced, native)
    legacyReader = legacy
    restore { loading = true; history = prefix; questionHeight = 880; height = 0 }
    assertEquals(0, list.layoutInfo.totalItemsCount)
    assertFalse(following)
    if (replace) {
      if (end) scroll.revealTurn("mancante") else scroll.jumpToEndAndFollow()
      advance(4)
    }
    if (end) scroll.jumpToEndAndFollow() else reveal()
    advance(gap)
    assertTrue(scroll.following.value)
    loading = false
    advance(125)
    assertEquals(41 + prefix, list.layoutInfo.totalItemsCount)
    assertTrue(following)
    assertFalse(list.isScrollInProgress)
    if (end) assertEquals(0, list.distanceToEnd()) else assertEquals((40 + prefix) to 0, place)
  }

  @Test fun lazyTurnDuringReload() = reload(true, false, false)
  @Test fun lazyEndDuringReload() = reload(true, true, true)
  @Test fun screenTurnDuringReload() = reload(false, true, false)
  @Test fun screenEndDuringReload() = reload(false, false, true)
  @Test fun commandAndDataTogether() = reload(true, true, false, gap = 0)
  @Test fun commandWithLongWait() = reload(false, false, true, gap = 100)
  @Test fun commandWithSmallOffset() = reload(false, false, false, offset = 38)
  @Test fun commandBeforeBoundary() = reload(true, false, true, offset = 95)
  @Test fun commandAtBoundary() = reload(true, false, false, offset = 96)
  @Test fun commandWithoutPrefix() = reload(false, true, true, prefix = 0)
  @Test fun replaceEndBeforeData() = reload(false, true, false, replace = true)
  @Test fun replaceTurnBeforeData() = reload(true, false, true, replace = true)
  @Test fun oldSaveWithoutReaderKey() = reload(true, false, false, legacy = true, gap = 100)
  @Test fun oldSaveWithShortWait() = reload(false, true, true, legacy = true)
  @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun nativeCommandDuringReload() = reload(false, false, false, native = true)

  private fun remapAt(phase: Remap, lazy: Boolean, prefix: Int = 3) {
    readTallRow(148, lazy, reduced = true)
    restore { history = prefix; remap = phase }
    assertEquals(null, remap)
    assertEquals(9 + prefix to 72, place)
    assertFalse(following)
    restore()
    assertEquals(9 + prefix to 72, place)
    assertFalse(following)
  }

  @Test fun firstLaunchedEffectInScreen() = remapAt(Remap.Before, false)
  @Test fun firstLaunchedEffectInList() = remapAt(Remap.Before, true)
  @Test fun lastLaunchedEffectInScreen() = remapAt(Remap.After, false)
  @Test fun lastLaunchedEffectInList() = remapAt(Remap.After, true)
  @Test fun placementInScreen() = remapAt(Remap.Placed, false)
  @Test fun placementInList() = remapAt(Remap.Placed, true)
  @Test fun placementAtSameNormalizedIndex() = remapAt(Remap.Placed, true, prefix = 1)

  @Test fun saveImmediatelyAfterRemapInEmptyList() {
    readTallRow(148, lazy = true, reduced = true)
    restore { loading = true }
    list.requestScrollToItem(12, 72)
    assertEquals(12 to 72, place)
    restore { history = 3; loading = false }
    assertEquals(12 to 72, place)
    assertFalse(following)
  }

  @Test fun saveAfterReaderMovedBeforeMount() {
    readTallRow(148, lazy = true, reduced = false)
    restore { history = 3; followMounted = false }
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(11)
    advance(10)
    val node = compose.onNodeWithTag("chat")
    node.performTouchInput { down(center); moveBy(Offset(0f, 72f), 100); moveBy(Offset(0f, 54f), 180) }
    advance(6)
    node.performTouchInput { cancel() }
    advance(10)
    val chosen = place
    assertTrue(chosen.first < 11)
    assertFalse(following)
    restore { followMounted = true }
    assertEquals(chosen, place)
    assertFalse(following)
  }

  @Test fun resaveAccessibleSelectionBeforeMount() {
    readTallRow(148, lazy = true, reduced = true)
    restore { history = 3; followMounted = false }
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(11)
    advance(10)
    assertEquals(11 to 0, place)
    restore { followMounted = true }
    assertEquals(11 to 0, place)
    assertFalse(following)
  }

  @Test fun resaveMeasuredRemapBeforeMount() {
    readTallRow(148, lazy = false, reduced = true)
    restore { history = 3; followMounted = false }
    list.requestScrollToItem(12, 72)
    advance(12)
    assertEquals(12 to 72, place)
    restore { followMounted = true }
    assertEquals(12 to 72, place)
    assertFalse(following)
  }

  @Test fun reverseDuringApproachAfterLoading() {
    readTallRow(148, lazy = true, reduced = false)
    restore { loading = true; history = 3; questionHeight = 880 }
    reveal()
    advance(5)
    loading = false
    advance(5)
    assertTrue(list.isScrollInProgress)
    assertTrue(list.dispatchRawDelta(-36f) < 0f)
    val hold = place
    advance(90)
    assertFalse(following)
    assertEquals(hold, place)
  }

  @Test fun conversationChangeReplacesCommandDuringReload() {
    readTallRow(148, lazy = true, reduced = true)
    restore { loading = true; history = 3; questionHeight = 880 }
    reveal()
    advance(5)
    conversation = "altra"
    loading = false
    advance(40)
    assertEquals(0, list.distanceToEnd())
    assertTrue(following)
  }

  private fun saveFirstMeasure(lazy: Boolean, phase: Remap, offset: Int, choose: Boolean = false) {
    readTallRow(offset, lazy, reduced = true)
    var saved: Map<String, List<Any?>>? = null
    restore {
      history = 3
      onMeasured = { chat, event ->
        if (phase == event && saved == null) {
          val measured = chat.list.layoutInfo.visibleItemsInfo
          assertTrue(measured.any { it.key == 9 })
          if (choose) chat.list.requestScrollToItem(12, 72)
          saved = registry.performSave()
          mounted = false
        }
      }
    }
    assertFalse(mounted)
    onMeasured = null
    registry = SaveableStateRegistry(checkNotNull(saved)) { true }
    mounted = true
    advance(20)
    assertFalse(following)
    assertEquals(12 to if (choose) 72 else offset, place)
    assertEquals(9, list.layoutInfo.visibleItemsInfo.first { it.index == place.first }.key)
  }

  @Test fun resaveWhilePlacedInList() = saveFirstMeasure(true, Remap.Placed, 148)
  @Test fun resaveWhilePlacedInScreen() = saveFirstMeasure(false, Remap.Placed, 148)
  @Test fun resaveAfterNormalizationInList() = saveFirstMeasure(true, Remap.Placed, 412)
  @Test fun resaveAfterNormalizationInScreen() = saveFirstMeasure(false, Remap.Placed, 412)
  @Test fun resaveBeforeFollowInList() = saveFirstMeasure(true, Remap.Before, 148)
  @Test fun resaveBeforeFollowInScreen() = saveFirstMeasure(false, Remap.Before, 148)
  @Test fun resaveAfterLargeOffsetBeforeFollowInList() = saveFirstMeasure(true, Remap.Before, 412)
  @Test fun resaveAfterLargeOffsetBeforeFollowInScreen() = saveFirstMeasure(false, Remap.Before, 412)
  @Test fun explicitChoiceWhilePlacedInList() = saveFirstMeasure(true, Remap.Placed, 148, choose = true)
  @Test fun explicitChoiceWhilePlacedInScreen() = saveFirstMeasure(false, Remap.Placed, 412, choose = true)

  private fun samePoint(lazy: Boolean, phase: Remap, choose: Boolean) {
    coincident = true
    readTallRow(412, lazy, reduced = false)
    var inspected = false
    restore {
      history = 3
      onMeasured = { chat, event ->
        if (phase == event && !inspected) {
          inspected = true
          assertEquals(12, chat.list.firstVisibleItemIndex)
          assertEquals(72, chat.list.firstVisibleItemScrollOffset)
          if (choose) chat.requestReadingPosition(12, 72)
        }
      }
    }
    assertTrue(inspected)
    assertFalse(following)
    assertEquals(12 to if (choose) 72 else 412, place)
    restore()
    assertEquals(12 to if (choose) 72 else 412, place)
  }

  @Test fun samePointListWithChoice() = samePoint(true, Remap.Placed, true)
  @Test fun samePointScreenWithChoice() = samePoint(false, Remap.Placed, true)
  @Test fun samePointListBeforeFollow() = samePoint(true, Remap.Before, true)
  @Test fun samePointScreenBeforeFollow() = samePoint(false, Remap.Before, true)
  @Test fun samePointListWithoutChoice() = samePoint(true, Remap.Placed, false)
  @Test fun samePointScreenWithoutChoice() = samePoint(false, Remap.Before, false)

  @Test fun saveExplicitChoiceCoincidingWithFirstMeasure() {
    coincident = true
    readTallRow(412, lazy = true, reduced = true)
    var saved: Map<String, List<Any?>>? = null
    restore {
      history = 3
      onMeasured = { chat, event ->
        if (event == Remap.Placed && saved == null) {
          assertEquals(12, chat.list.firstVisibleItemIndex)
          assertEquals(72, chat.list.firstVisibleItemScrollOffset)
          chat.requestReadingPosition(12, 72)
          saved = registry.performSave()
          mounted = false
        }
      }
    }
    onMeasured = null
    registry = SaveableStateRegistry(checkNotNull(saved)) { true }
    mounted = true
    advance(20)
    assertFalse(following)
    assertEquals(12 to 72, place)
  }

  @Test fun lateReaderAfterObserverDisposal() {
    readTallRow(148, lazy = true, reduced = false)
    restore { loading = true }
    followMounted = false
    advance(5)
    history = 3
    loading = false
    advance(15)
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(11)
    advance(8)
    assertEquals(11 to 0, place)
    restore { followMounted = true }
    assertEquals(11 to 0, place)
    assertFalse(following)
  }

  @Test fun readingPositionWhileWaitingForFirstData() {
    start(lazy = true, reduced = true)
    loading = true
    conversation = "nuova"
    advance(4)
    assertEquals(0, list.layoutInfo.totalItemsCount)
    scroll.requestReadingPosition(9)
    loading = false
    advance(15)
    assertEquals(9 to 0, place)
    assertFalse(following)
  }

  @Test fun readingPositionNearBottomIsNotAReturnGesture() {
    readTallRow(148, lazy = true, reduced = true)
    scroll.requestReadingPosition(40)
    advance(12)
    assertEquals(0, list.distanceToEnd())
    assertFalse(following)
    val hold = place
    height = 800
    advance(20)
    assertEquals(hold, place)
    scroll.jumpToEndAndFollow()
    advance(10)
    assertTrue(following)
    assertEquals(0, list.distanceToEnd())
  }

  private fun appNearEnd(lazy: Boolean, reduced: Boolean, afterRestore: Boolean) {
    height = 832
    start(lazy = lazy, reduced = reduced)
    if (afterRestore) {
      list.dispatchRawDelta(-60f)
      advance(8)
      assertFalse(following)
      restore { history = 3 }
    }
    fun settle() {
      advance(12)
      compose.waitForIdle()
      advance(10)
    }
    for (from in listOf(60, 95, 96, 97)) for (to in listOf(31, 0)) {
      scroll.jumpToEndAndFollow()
      advance(90)
      val end = place
      assertTrue(following)
      assertEquals(0, list.distanceToEnd())
      assertEquals(-from.toFloat(), list.dispatchRawDelta(-from.toFloat()), .1f)
      settle()
      assertFalse(following)
      assertEquals(from, list.distanceToEnd())
      val target = end.second - to
      scroll.requestReadingPosition(end.first, target)
      assertFalse(scroll.following.value)
      settle()
      assertEquals(end.first to target, place)
      assertEquals(-target, list.layoutInfo.visibleItemsInfo.last().offset)
      assertEquals(to, list.distanceToEnd())
      val saved = registry.performSave().values.flatten().filterIsInstance<List<*>>().single { it.getOrNull(8) == conversation }
      assertEquals(0, saved[3])
      assertEquals("q1", saved.last())
      assertFalse(following)
      val hold = place
      if (afterRestore) {
        restore()
        margin += 60
      } else height += 90
      advance(100)
      compose.waitForIdle()
      assertFalse(following)
      assertEquals(hold, place)
      assertEquals(-target, list.layoutInfo.visibleItemsInfo.last().offset)
      assertEquals(to + if (afterRestore) 120 else 180, list.distanceToEnd())
      margin = 120
      height = 832
      settle()
    }
  }

  @Test fun nearEndLazy() = appNearEnd(true, false, false)
  @Test fun nearEndScreen() = appNearEnd(false, false, false)
  @Test fun nearEndLazyReduced() = appNearEnd(true, true, false)
  @Test fun nearEndScreenReduced() = appNearEnd(false, true, false)
  @Test fun nearEndLazyRestored() = appNearEnd(true, false, true)
  @Test fun nearEndScreenRestored() = appNearEnd(false, false, true)
  @Test fun nearEndLazyRestoredReduced() = appNearEnd(true, true, true)
  @Test fun nearEndScreenRestoredReduced() = appNearEnd(false, true, true)

  @Test fun aNewCommandReplacesTheNearEndChoice() {
    height = 832
    start(lazy = true)
    val end = place
    list.dispatchRawDelta(-60f)
    advance(8)
    scroll.requestReadingPosition(end.first, end.second - 31)
    scroll.requestReadingPosition(end.first, end.second - 20)
    advance(25)
    assertFalse(following)
    assertEquals(20, list.distanceToEnd())
    list.dispatchRawDelta(8f)
    advance(10)
    assertTrue(following)
    height += 90
    advance(85)
    assertEquals(0, list.distanceToEnd())
    scroll.requestReadingPosition(end.first, end.second - 31)
    scroll.jumpToEndAndFollow()
    advance(90)
    assertTrue(following)
    assertEquals(0, list.distanceToEnd())
  }
}

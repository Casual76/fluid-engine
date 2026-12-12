package dev.antigravity.fluidengine.aiui.aria

import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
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

/** Posizione e destinatario delle azioni nel pannello già aperto. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h780dp-xhdpi")
class R38E124ReadingTest {
  @get:Rule val compose = createComposeRule()
  private var registry by mutableStateOf(SaveableStateRegistry(null) { true })
  private var mounted by mutableStateOf(true)
  private var page by mutableStateOf(emptyList<FluidAskAriaTurn>())
  private var partial by mutableStateOf(false)
  private lateinit var state: FluidAskAriaState
  private val a = FluidAskAriaTurn("a", "Alfa", FluidAriaState.Done,
    answer = (1..30).joinToString("\n\n") { "Paragrafo alfa numero $it." })
  private val b = a.copy(id = "b", question = "Beta", answer = "Testo di Beta")
  private val intro = a.copy(id = "h", question = "Introduzione", answer = "Riga introduttiva.\n\n".repeat(12))
  private val d = a.copy(id = "d", question = "Delta", answer = "Testo di Delta")
  private val copied = mutableListOf<String?>()
  private val scroll get() = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
  private val previous get() = compose.onNodeWithContentDescription("Risposta precedente")
  private val copy get() = compose.onNodeWithTag(FluidAskAriaTags.Copy)
  private val position get() = scroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].let {
    it.value() to it.maxValue()
  }

  private fun tick(count: Int = 90) {
    repeat(count) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun start(reduced: Boolean, history: Boolean, introduction: Boolean = false) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        CompositionLocalProvider(
          LocalFluidMotionPolicy provides FluidMotionPolicy(if (reduced) 0f else 1f),
          LocalSaveableStateRegistry provides registry,
        ) {
          if (mounted) Box(Modifier.fillMaxSize()) {
            val owner = rememberFluidAskAriaState()
            SideEffect { state = owner }
            val glass = rememberGlassBackdrop()
            FluidAskAriaHome(owner, backdrop = glass)
            FluidAskAria(owner, page, glass, onSend = {}, conversationKey = owner.conversationKey,
              onCopy = { copied.add(owner.turn?.id) }, recovering = partial)
          }
        }
      }
    }
    tick()
    state.openField()
    tick()
    page = when {
      introduction -> listOf(intro, a, b)
      history -> listOf(a, b)
      else -> listOf(a)
    }
    tick()
    if (!history) {
      scroll.performTouchInput { swipeUp() }
      tick(120)
    }
    assertTrue(position.first > 0 && position.first == position.second)
  }

  private fun restore(next: List<FluidAskAriaTurn>, loading: Boolean = false) {
    val key = state.conversationKey
    val bundle = registry.performSave()
    mounted = false
    tick(4)
    registry = SaveableStateRegistry(bundle) { true }
    partial = loading
    page = if (loading) emptyList() else next
    mounted = true
    tick()
    assertNotEquals(key, state.conversationKey)
    if (loading) {
      partial = false
      page = next
    }
  }

  private fun promote(history: Boolean, reduced: Boolean, away: Boolean, queue: Boolean = false, loading: Boolean = false) {
    start(reduced, history)
    val before = page
    val start = before + if (queue) d.copy(queued = true, state = FluidAriaState.UsingTools, answer = "") else d
    if (away) restore(start, loading) else page = start
    if (queue) {
      tick()
      page = before + d
    }
    tick(200)
    assertEquals(d, state.turn)
    assertEquals(before, state.earlier)
    assertEquals(position.second, position.first)
    compose.onNodeWithText(d.question).assertIsDisplayed()
    compose.onNodeWithText(d.answer, substring = true).assertIsDisplayed()
    copy.assertIsDisplayed().performClick()
    assertEquals(listOf(d.id), copied)
  }

  @Test fun liveLong() = promote(false, false, false)
  @Test fun liveLongReduced() = promote(false, true, false)
  @Test fun liveAfterB() = promote(true, false, false)
  @Test fun restoredAfterB() = promote(true, false, true)
  @Test fun restoredAfterA() = promote(false, false, true)
  @Test fun restoredAfterALoading() = promote(false, true, true, loading = true)
  @Test fun liveQueue() = promote(false, false, false, queue = true)
  @Test fun restoredQueue() = promote(true, true, true, queue = true)

  private fun stayAtPrevious(away: Boolean) {
    start(false, true)
    previous.performClick()
    tick()
    compose.onNodeWithText(a.question).assertIsDisplayed()
    val chosen = position.first
    if (away) restore(page)
    page = listOf(a, b.copy(answer = "Altre righe.\n\n".repeat(12)))
    tick(150)
    assertEquals(chosen, position.first)
    compose.onNodeWithText(a.question).assertIsDisplayed()
  }

  @Test fun sameIdRetainsPrevious() = stayAtPrevious(false)
  @Test fun sameIdRestoresPrevious() = stayAtPrevious(true)

  @Test fun reverseDuringGrowth() {
    start(false, true)
    page = page + d.copy(answer = "Testo lungo.\n\n".repeat(24))
    tick(4)
    scroll.performTouchInput { down(center); moveBy(Offset(0f, 160f), 120) }
    tick(4)
    scroll.performTouchInput { cancel() }
    tick(6)
    val chosen = position.first
    assertTrue(chosen < position.second)
    tick(150)
    assertEquals(chosen, position.first)
  }

  @Test fun oldPreviousIsNotTheNewPrevious() {
    start(true, true)
    val click = checkNotNull(previous.fetchSemanticsNode().config[SemanticsActions.OnClick].action)
    page = listOf(a, b.copy(answer = a.answer), d)
    tick(200)
    compose.onNodeWithText(d.answer, substring = true).assertIsDisplayed()
    click()
    tick()
    compose.onNodeWithText(d.answer, substring = true).assertIsDisplayed()
    previous.performClick()
    tick()
    compose.onNodeWithText(b.question).assertIsDisplayed()
    compose.onNodeWithText(d.answer, substring = true).assertIsNotDisplayed()
  }

  @Test fun previousStaysInViewDuringPromotion() {
    start(false, true)
    previous.performClick()
    tick()
    val chosen = position.first
    assertTrue(chosen < position.second)
    page = page + d
    tick(150)
    assertEquals(chosen, position.first)
    compose.onNodeWithText(a.question).assertIsDisplayed()
    restore(page)
    tick()
    assertEquals(chosen, position.first)
    compose.onNodeWithText(a.question).assertIsDisplayed()
  }

  @Test fun sameHashDoesNotMakeTwoTurnsTheSame() {
    start(true, false)
    val first = b.copy(id = "Aa")
    val second = d.copy(id = "BB")
    assertEquals(first.id.hashCode(), second.id.hashCode())
    page = listOf(a, first)
    tick()
    previous.performClick()
    tick()
    assertTrue(position.first < position.second)
    restore(listOf(a, first, second))
    tick()
    assertEquals(position.second, position.first)
    compose.onNodeWithText(second.answer, substring = true).assertIsDisplayed()
  }

  private fun reloadPartial(rows: List<FluidAskAriaTurn>, frames: Int) {
    val key = state.conversationKey
    val bundle = registry.performSave()
    mounted = false
    tick(7)
    registry = SaveableStateRegistry(bundle) { true }
    partial = true
    page = rows
    mounted = true
    tick(frames)
    assertNotEquals(key, state.conversationKey)
  }

  private fun recoverPoint(
    reduced: Boolean, introduction: Boolean, frames: Int, twice: Boolean = false, bottom: Boolean = false,
  ) {
    start(reduced, history = true, introduction = introduction)
    val rows = page
    if (!bottom) {
      previous.performClick()
      tick()
      if (!introduction) {
        scroll.performTouchInput { down(center); moveBy(Offset(0f, -390f), 270) }
        tick(4)
        scroll.performTouchInput { cancel() }
        tick(30)
      }
    }
    val chosen = position
    if (!bottom) {
      assertTrue(chosen.first > 0 && chosen.first < chosen.second)
      assertEquals(if (introduction) 818f else 358f, chosen.first)
    }
    reloadPartial(listOf(b), frames)
    assertEquals(0f to 0f, position)
    if (twice) reloadPartial(listOf(b), 10)
    page = rows
    partial = false
    tick(190)
    assertEquals(chosen, position)
    tick(60)
    assertEquals(chosen, position)
    copy.assertIsDisplayed().performClick()
    assertEquals(listOf(b.id), copied)
  }

  @Test fun restoreGestureAfterBriefTail() = recoverPoint(false, false, 4)
  @Test fun restoreGestureAfterLongTail() = recoverPoint(true, false, 75)
  @Test fun restoreGestureAfterBriefTailReduced() = recoverPoint(true, false, 4)
  @Test fun restoreGestureAfterLongTailWithMotion() = recoverPoint(false, false, 75)
  @Test fun restorePreviousAfterBriefTail() = recoverPoint(true, true, 4)
  @Test fun restorePreviousAfterLongTail() = recoverPoint(false, true, 75)
  @Test fun restoreGestureTwice() = recoverPoint(true, false, 4, twice = true)
  @Test fun restoreGestureTwiceWithMotion() = recoverPoint(false, false, 75, twice = true)
  @Test fun restorePreviousTwice() = recoverPoint(false, true, 75, twice = true)
  @Test fun restorePreviousTwiceReduced() = recoverPoint(true, true, 4, twice = true)
  @Test fun restoreBottomTwice() = recoverPoint(false, true, 4, twice = true, bottom = true)

  private fun abandonDeferred(choice: String) {
    start(true, history = true, introduction = true)
    previous.performClick()
    tick()
    val saved = position.first
    assertTrue(saved > 0)
    val all = page
    val shorter = a.copy(answer = "Paragrafo breve.\n\n".repeat(13))
    reloadPartial(if (choice == "turn") listOf(b) else listOf(shorter, b), 40)
    when (choice) {
      "turn" -> {
        page = all + d
        partial = false
        tick(160)
        assertEquals(d, state.turn)
        assertEquals(position.second, position.first)
        return
      }
      "previous" -> { previous.performClick(); tick() }
      "gesture" -> {
        assertTrue(position.second in 1f..(saved - 1))
        scroll.performTouchInput { down(center); moveBy(Offset(0f, 130f), 200) }
        tick(4)
        scroll.performTouchInput { cancel() }
        tick(8)
        assertTrue(position.first < position.second)
      }
      "short" -> { partial = false; tick(100) }
    }
    val held = position.first
    assertTrue(held < saved)
    page = all
    partial = false
    tick(130)
    assertEquals(held, position.first)
  }

  @Test fun newTurnDiscardsRestore() = abandonDeferred("turn")
  @Test fun previousDiscardsRestore() = abandonDeferred("previous")
  @Test fun gestureDiscardsRestore() = abandonDeferred("gesture")
  @Test fun finalShorterHistoryDiscardsRestore() = abandonDeferred("short")

  @Test fun newChatDiscardsRestore() {
    start(false, history = true, introduction = true)
    previous.performClick()
    tick()
    assertEquals(818f, position.first)
    reloadPartial(listOf(b), 75)
    assertEquals(0f to 0f, position)
    val old = state.conversationKey
    compose.onNodeWithTag(FluidAskAriaTags.Logo).assertIsDisplayed().performClick()
    page = emptyList()
    partial = false
    tick()
    assertNotEquals(old, state.conversationKey)
    assertNull(state.turn)
    page = listOf(a.copy(id = "nuovo"), d)
    tick(160)
    assertTrue(position.second > 818f)
    assertEquals(position.second, position.first)
    copy.assertIsDisplayed().performClick()
    assertEquals(listOf(d.id), copied)
  }
}

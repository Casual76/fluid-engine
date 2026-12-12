package dev.antigravity.fluidengine.aiui.aria

import android.os.Looper
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** La risposta e le azioni devono sopravvivere al cambio di domanda, anche mentre il vetro si chiude. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h780dp-xhdpi")
class R38E124TransitionTest {
  @get:Rule val compose = createComposeRule()
  private val state = FluidAskAriaState()
  private val key = state.conversationKey
  private val a = FluidAskAriaTurn("a", "Prima", FluidAriaState.Answering, answer = "Inizio")
  private val b = FluidAskAriaTurn("b", "Seconda", FluidAriaState.UsingTools, queued = true)
  private val doneA = a.copy(state = FluidAriaState.Done, answer = "Testo del primo turno")
  private val thinking = b.copy(queued = false, state = FluidAriaState.Thinking)
  private val doneB = thinking.copy(state = FluidAriaState.Done, answer = "Risposta di B")
  private val d = b.copy(id = "d", question = "Quarta")
  private val tags = FluidAskAriaTags
  private val sends = mutableListOf<FluidAskAriaRequest>()
  private val actions = mutableListOf<String?>()
  private var mounted by mutableStateOf(true)
  private data class Page(val turns: List<FluidAskAriaTurn>, val partial: Boolean = false)
  private val flow = MutableStateFlow(Page(emptyList()))

  private fun tick(count: Int = 60) {
    repeat(count) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun host(action: String? = tags.Copy, reduced: Boolean = true, proposal: Boolean = false) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(if (reduced) 0f else 1f)) {
          if (mounted) Box(Modifier.fillMaxSize()) {
            val glass = rememberGlassBackdrop()
            val page by flow.collectAsState()
            val owner = state.turn
            FluidAskAriaHome(state, backdrop = glass)
            FluidAskAria(
              state, page.turns, glass, { sends.add(it) }, recovering = page.partial, conversationKey = key,
              onCopy = if (action == tags.Copy) ({ actions.add(state.turn?.id) }) else null,
              onContinue = if (action == tags.Continue) ({ actions.add(state.turn?.id) }) else null,
              onClose = { actions.add("chiudi") },
              onStop = { actions.add(state.turn?.id) },
              onRetry = if (action == tags.Retry) ({ actions.add(state.turn?.id) }) else null,
              details = if (!proposal) null else ({
                Text("Proposta ${owner?.question}", Modifier.fillMaxWidth().height(40.dp).testTag("proposta")
                  .clickable { actions.add(owner?.id) })
              }),
            )
          }
        }
      }
    }
    tick()
    state.openField()
    tick()
  }

  private fun publish(vararg turns: FluidAskAriaTurn, partial: Boolean = false) {
    flow.value = Page(turns.toList(), partial)
    tick()
  }

  private fun tag(id: String) = compose.onNodeWithTag(id)

  private fun send(button: Boolean = true): FluidAskAriaRequest {
    val before = sends.size
    if (button) tag(tags.Send).assertIsDisplayed().performClick() else checkNotNull(state.submit())
    assertEquals(before + 1, sends.size)
    assertEquals(sends.size, sends.map { it.id }.distinct().size)
    return sends.last().also {
      assertEquals("Terza", it.text)
      assertEquals(it, state.pending)
    }
  }

  private fun sendC(): FluidAskAriaRequest {
    state.draft = "Terza"
    tick()
    return send().also { tick() }
  }

  private fun resend(
    survivor: FluidAskAriaTurn?, action: String? = tags.Copy, button: Boolean = true,
    reduced: Boolean = true, immediate: Boolean = false, history: Boolean = true,
  ) {
    host(action, reduced)
    if (survivor == null) {
      if (history) publish(doneA, doneB) else publish(doneB)
      state.draft = "Terza"
    } else {
      publish(a, b)
      val c = sendC()
      publish(doneA, survivor)
      state.release(c.id)
      tick()
      if (survivor != doneB) publish(doneA, doneB)
    }
    tick()
    compose.onNodeWithText(doneB.answer, substring = true).assertIsDisplayed()
    if (action != null) tag(action).assertIsDisplayed()
    if (history) compose.onNodeWithContentDescription("Risposta precedente").assertIsDisplayed()
    val next = send(button)
    val accepted = b.copy(id = next.id, question = next.text)
    if (immediate) flow.value = Page(listOf(doneA, doneB, accepted))
    tick()
    assertTrue(actions.isEmpty())
    tag(tags.Stop).assertIsDisplayed()
    tag(tags.Copy).assertDoesNotExist()
    tag(tags.Continue).assertDoesNotExist()
    if (immediate) {
      assertNull(state.pending)
      assertEquals(accepted, state.turn)
      assertEquals(listOf(doneA, doneB), state.earlier)
      publish(doneA, doneB, accepted.copy(queued = false, state = FluidAriaState.Done, answer = "Terza risposta"))
    } else {
      assertEquals(next, state.pending)
      assertEquals(FluidAskAriaStage.Working, state.stage)
      tag(tags.Answer).assertDoesNotExist()
      state.release(next.id)
      tick()
      assertEquals(doneB, state.turn)
    }
    if (action != null) {
      tag(action).assertIsDisplayed().performClick()
      assertEquals(listOf(if (immediate) next.id else b.id), actions)
    }
    mounted = false
    tick()
    assertEquals(if (survivor == null) 1 else 2, sends.size)
  }

  @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun restoredDraftWithCopy() = resend(thinking)
  @Test fun continueWithoutCopy() = resend(b, action = tags.Continue)
  @Test fun viaSubmit() = resend(doneB, button = false)
  @Test fun withMotion() = resend(thinking, reduced = false)
  @Test fun immediateConfirmation() = resend(thinking, immediate = true)
  @Test fun directWithHistory() = resend(null)
  @Test fun directWithoutHistory() = resend(null, history = false)
  @Test fun withoutActions() = resend(thinking, action = null)

  private fun promote(partial: Boolean, reduced: Boolean) {
    host(reduced = reduced)
    publish(doneA)
    tag(tags.Copy).assertIsDisplayed()
    publish(doneA, d, partial = partial)
    tag(tags.Copy).assertDoesNotExist()
    tag(tags.Stop).assertIsDisplayed()
    compose.onNodeWithContentDescription("Risposta precedente").performClick()
    tick()
    compose.onNodeWithText(doneA.answer, substring = true).assertIsDisplayed()
    publish(doneA, d.copy(queued = false, state = FluidAriaState.Done, answer = "Risposta di D"))
    tag(tags.Copy).assertIsDisplayed().performClick()
    assertEquals(listOf(d.id), actions)
    assertTrue(sends.isEmpty())
    mounted = false
    tick()
  }

  @Test fun promoteInPartial() = promote(true, true)
  @Test fun promoteInComplete() = promote(false, false)

  // Il comando era stato acquisito dal nodo della risposta precedente. Un invio
  // può cambiare il turno prima che arrivi l'azione o finisca l'animazione.
  private fun actionInFlight(action: String) {
    host(action, reduced = false)
    publish(doneA, doneB)
    state.draft = "Terza"
    tick()
    val click = checkNotNull(tag(action).fetchSemanticsNode().config[SemanticsActions.OnClick].action)
    val c = send()
    click()
    tick()
    assertTrue(actions.isEmpty())
    assertEquals(c, state.pending)
    tag(tags.Stop).assertIsDisplayed()
    tag(action).assertDoesNotExist()
  }

  @Test fun lateCopyCannotActOnTheNextTurn() = actionInFlight(tags.Copy)
  @Test fun lateContinueCannotActOnTheNextTurn() = actionInFlight(tags.Continue)

  private fun closedHome(ready: Boolean) {
    val home = tag(tags.Home).assertIsDisplayed().fetchSemanticsNode().config
    assertFalse(state.isOpen)
    assertFalse(state.keyboard)
    assertEquals(ready, state.unread)
    assertEquals(if (ready) 1 else 0, state.nudges)
    assertEquals(if (ready) FluidAriaState.Done else FluidAriaState.Idle, state.markState)
    assertEquals(if (ready) "Aria: risposta pronta" else null, home.getOrNull(SemanticsProperties.StateDescription))
    assertEquals(if (ready) LiveRegionMode.Polite else null, home.getOrNull(SemanticsProperties.LiveRegion))
    tag(tags.Dock).assertDoesNotExist()
  }

  private fun closed(early: Boolean, partial: Boolean, history: Boolean, seen: Boolean = false, close: Boolean = false) {
    host()
    if (history) publish(a, b) else publish(b)
    if (seen) publish(doneA, doneB)
    val c = sendC()
    if (close) state.close() else state.onPageInteraction()
    tick()
    val replies = if (history) listOf(doneA, doneB) else listOf(doneB)
    if (early) state.release(c.id)
    publish(*replies.toTypedArray(), partial = partial)
    if (!early) state.release(c.id)
    tick()
    assertEquals("Terza", state.draft)
    closedHome(!seen)
    publish(*replies.toTypedArray(), d.copy(id = c.id))
    publish(*replies.toTypedArray())
    closedHome(!seen)
    tag(tags.Home).performClick()
    tick()
    compose.onNodeWithText(doneB.answer, substring = true).assertIsDisplayed()
    assertFalse(state.keyboard)
    assertFalse(state.unread)
    assertEquals(if (seen) 0 else 1, state.nudges)
  }

  @Test fun doneBeforeRefusal() = closed(false, false, true)
  @Test fun refusalBeforeDone() = closed(true, false, true)
  @Test fun partialBeforeRefusal() = closed(false, true, true)
  @Test fun partialAfterRefusal() = closed(true, true, true)
  @Test fun loneDoneDuringPending() = closed(false, false, false)
  @Test fun loneRefusedBeforeDone() = closed(true, false, false)
  @Test fun alreadySeenBeforeSending() = closed(false, false, true, seen = true)
  @Test fun explicitCloseDoesNotReopen() = closed(false, true, true, close = true)

  private fun discardCompletion(replace: Boolean) {
    host()
    publish(a, b)
    val c = sendC()
    state.onPageInteraction()
    tick()
    publish(doneA, doneB)
    if (replace) publish(doneA, doneB, d) else publish(doneA)
    state.release(c.id)
    tick()
    assertEquals(if (replace) d else doneA, state.turn)
    assertFalse(state.unread)
    assertEquals(0, state.nudges)
    assertFalse(state.isOpen)
  }

  @Test fun removedSurvivorStaysSilent() = discardCompletion(false)
  @Test fun replacedSurvivorStaysSilent() = discardCompletion(true)

  @Test fun confirmationSupersedesTheUnseenAnswer() {
    host()
    publish(a, b)
    val c = sendC()
    state.onPageInteraction()
    tick()
    publish(doneA, doneB)
    val accepted = d.copy(id = c.id, question = c.text)
    publish(doneA, doneB, accepted)
    state.release(c.id)
    assertFalse(state.unread)
    assertEquals(0, state.nudges)
    assertEquals(accepted, state.turn)
    publish(doneA, doneB, accepted.copy(queued = false, state = FluidAriaState.Done, answer = "Nuova"))
    closedHome(true)
  }

  @Test fun newConversationRejectsTheOldCompletion() {
    host()
    publish(a, b)
    val c = sendC()
    state.onPageInteraction()
    tick()
    publish(doneA, doneB, partial = true)
    tag(tags.Home).performClick()
    tick()
    tag(tags.Logo).performClick()
    tick()
    assertNotEquals(key, state.conversationKey)
    state.release(c.id)
    publish(doneA, doneB)
    assertNull(state.turn)
    assertFalse(state.unread)
    assertEquals(0, state.nudges)
  }

  private fun staleAction(
    action: String, touch: Boolean, partial: Boolean = false, confirmAfter: Int? = null, same: Boolean = false,
  ) {
    host(action, reduced = !partial)
    val first = if (action == tags.Retry) doneB.copy(state = FluidAriaState.Error, error = "Errore", retryable = true)
      else doneB
    publish(doneA, first)
    state.draft = "Terza"
    tick()
    val node = tag(action).assertIsDisplayed()
    val old = checkNotNull(node.fetchSemanticsNode().config[SemanticsActions.OnClick].action)
    if (touch) node.performTouchInput { down(center) }
    val next = when {
      same -> first
      confirmAfter == null -> first.copy(id = "d", question = "Quarta", answer = "Testo di D")
      else -> {
        val c = send(button = !touch)
        tick(confirmAfter)
        first.copy(id = c.id, question = c.text, answer = "Testo di C")
      }
    }
    if (partial || confirmAfter != null) publish(doneA, first, next, partial = partial) else publish(doneA, next)
    compose.onNodeWithText(next.answer, substring = true).assertIsDisplayed()
    tag(action).assertIsDisplayed()
    if (touch) compose.onRoot().performTouchInput { up() } else old()
    tick()
    assertEquals(if (same) listOf(first.id) else emptyList<String>(), actions)
    assertEquals(FluidAskAriaStage.Open, state.stage)
    assertEquals(next, state.turn)
    if (!same) {
      tag(action).performTouchInput { click() }
      tick()
      when (action) {
        tags.Reduce -> assertEquals(FluidAskAriaStage.Brief, state.stage)
        tags.Close -> assertEquals(listOf("chiudi"), actions)
        else -> assertEquals(listOf(next.id), actions)
      }
    }
    assertEquals(if (confirmAfter == null) 0 else 1, sends.size)
  }

  @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun copyAfterRecomposition() = staleAction(tags.Copy, false, confirmAfter = 0)
  @Test fun pressedCopyThenPartial() = staleAction(tags.Copy, true, partial = true)
  @Test fun pressedContinueThenComplete() = staleAction(tags.Continue, true)
  @Test fun oldContinueAfterTwoFrames() = staleAction(tags.Continue, false, partial = true, confirmAfter = 2)
  @Test fun closeAfterRecomposition() = staleAction(tags.Close, false)
  @Test fun reduceWhilePressed() = staleAction(tags.Reduce, true)
  @Test fun retryAfterRecomposition() = staleAction(tags.Retry, false)
  @Test fun pressedRetry() = staleAction(tags.Retry, true)
  @Test fun sameTurnAcceptsThePress() = staleAction(tags.Copy, true, same = true)

  private fun proposalOnExit(held: Boolean, reduced: Boolean) {
    host(reduced = reduced, proposal = true)
    publish(doneA, doneB)
    state.draft = "Terza"
    tick()
    val proposal = tag("proposta").assertIsDisplayed()
    proposal.performClick()
    assertEquals(listOf("b"), actions)
    actions.clear()
    val center = proposal.fetchSemanticsNode().boundsInRoot.center
    if (held) proposal.performTouchInput { down(center) }
    val pending = send(button = false)
    tick(1)
    tag("proposta").assertDoesNotExist()
    compose.onNodeWithText(doneB.answer, substring = true, useUnmergedTree = true).assertExists()
    compose.onNodeWithText("Proposta Terza", useUnmergedTree = true).assertDoesNotExist()
    compose.onRoot().performTouchInput { if (held) up() else click(center) }
    tick(2)
    assertTrue("Azione durante l'uscita: $actions", actions.isEmpty())
    compose.onNodeWithText("Proposta Terza", useUnmergedTree = true).assertDoesNotExist()
    assertEquals(pending, state.pending)
    val third = doneB.copy(id = pending.id, question = pending.text, answer = "Testo di C")
    publish(doneA, doneB, third)
    compose.onNodeWithText("Proposta Terza").assertIsDisplayed().performTouchInput { click() }
    assertEquals(listOf(third.id), actions)
    assertEquals(1, sends.size)
  }

  @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun releaseProposalDuringExit() = proposalOnExit(true, false)
  @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun pressProposalDuringExit() = proposalOnExit(false, false)
  @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun reducedProposalDuringExit() = proposalOnExit(true, true)
  @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun reducedNewTapOnExitingProposal() = proposalOnExit(false, true)

  private fun peekAtPending(history: Boolean, partial: Boolean, earlyRelease: Boolean, seen: Boolean = false) {
    host()
    if (history) publish(a, b) else publish(b)
    if (seen) publish(doneA, doneB)
    val c = sendC()
    state.onPageInteraction()
    tick()
    val answer = if (history) listOf(doneA, doneB) else listOf(doneB)
    if (!earlyRelease) publish(*answer.toTypedArray(), partial = partial)
    tag(tags.Home).performClick()
    tick()
    assertEquals(c, state.pending)
    tag(tags.Stop).assertIsDisplayed()
    compose.onNodeWithText(doneB.answer, substring = true, useUnmergedTree = true).assertDoesNotExist()
    tag(tags.Copy).assertDoesNotExist()
    if (!earlyRelease) publish(doneB, partial = true)
    state.onPageInteraction()
    tick()
    state.release(c.id)
    if (earlyRelease) publish(*answer.toTypedArray(), partial = partial)
    tick()
    closedHome(!seen)
    publish(*answer.toTypedArray(), d.copy(id = c.id))
    publish(*answer.toTypedArray())
    closedHome(!seen)
    tag(tags.Home).performClick()
    tick()
    compose.onNodeWithText(doneB.answer, substring = true).assertIsDisplayed()
    assertFalse(state.unread)
    assertFalse(state.keyboard)
  }

  @Test fun peekAtCDuringFullReply() = peekAtPending(true, false, false)
  @Test fun peekAtCDuringPartialReply() = peekAtPending(false, true, false)
  @Test fun peekThenReleaseBeforeFullReply() = peekAtPending(true, false, true)
  @Test fun peekThenReleaseBeforePartialReply() = peekAtPending(false, true, true)
  @Test fun peekAfterReadingB() = peekAtPending(true, false, false, seen = true)

  private fun stopAfterPromotion(touch: Boolean, same: Boolean) {
    host()
    publish(doneA, b)
    val stop = tag(tags.Stop).assertIsDisplayed()
    val old = checkNotNull(stop.fetchSemanticsNode().config[SemanticsActions.OnClick].action)
    if (touch) stop.performTouchInput { down(center) }
    if (same) publish(doneA, thinking) else publish(doneA, doneB, d)
    assertEquals(if (same) thinking else d, state.turn)
    if (touch) compose.onRoot().performTouchInput { up() } else old()
    tick()
    if (!same) {
      assertTrue(actions.isEmpty())
      tag(tags.Stop).assertIsDisplayed().performTouchInput { click() }
    }
    assertEquals(listOf(if (same) b.id else d.id), actions)
  }

  @Test fun stopCommandCannotStopTheNextTurn() = stopAfterPromotion(false, false)
  @Test fun stopContactCannotStopTheNextTurn() = stopAfterPromotion(true, false)
  @Test fun stopSameIdStillWorks() = stopAfterPromotion(true, true)

  @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun contactOnDetailsCannotTransferDuringDirectPromotion() {
    host(proposal = true)
    publish(doneA, doneB)
    tag("proposta").performTouchInput { down(center) }
    publish(doneA, doneB, d.copy(state = FluidAriaState.Done, queued = false, answer = "Testo di Delta"))
    compose.onNodeWithText("Proposta Quarta").assertIsDisplayed()
    compose.onRoot().performTouchInput { up() }
    tick()
    assertTrue(actions.isEmpty())
    tag("proposta").performTouchInput { click() }
    assertEquals(listOf(d.id), actions)
  }

  @Test fun oldSurfaceCannotCommandTheSameSharedState() {
    host()
    publish(doneA, doneB)
    val old = checkNotNull(tag(tags.Copy).assertIsDisplayed().fetchSemanticsNode().config[SemanticsActions.OnClick].action)
    mounted = false
    tick()
    old()
    assertEquals(FluidAskAriaStage.Open, state.stage)
    mounted = true
    tick()
    assertEquals(key, state.conversationKey)
    assertEquals(doneB, state.turn)
    tag(tags.Copy).assertIsDisplayed()
    old()
    assertTrue(actions.isEmpty())
    tag(tags.Copy).performClick()
    assertEquals(listOf("b"), actions)
  }
}

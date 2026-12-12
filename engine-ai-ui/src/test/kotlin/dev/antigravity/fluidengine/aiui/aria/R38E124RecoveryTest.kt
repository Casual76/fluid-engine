package dev.antigravity.fluidengine.aiui.aria

import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h780dp-xhdpi")
class R38E124RecoveryTest {
  @get:Rule val compose = createComposeRule()
  private val state = FluidAskAriaState()
  private val a = FluidAskAriaTurn("a", "Prima", FluidAriaState.Answering, answer = "Inizio")
  private val done = a.copy(state = FluidAriaState.Done, answer = "Testo completo")
  private val b = FluidAskAriaTurn("b", "Seconda", FluidAriaState.UsingTools, queued = true)
  private data class Delivery(val key: String, val turns: List<FluidAskAriaTurn>, val partial: Boolean)
  private val flow = MutableStateFlow(Delivery(state.conversationKey, emptyList(), false))
  private var sent: Pair<String, FluidAskAriaRequest>? = null
  private lateinit var pearl: AriaPearl
  private var copies = 0
  private var stops = 0

  private fun settle() {
    repeat(36) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun publish(vararg turns: FluidAskAriaTurn, partial: Boolean = false) {
    flow.value = Delivery(state.conversationKey, turns.toList(), partial)
    settle()
  }

  private fun host(single: Boolean = false) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        CompositionLocalProvider(
          LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
          LocalAriaPearlProbe provides { pearl = it },
        ) {
          val origin = state.conversationKey
          val data by flow.collectAsState()
          val glass = rememberGlassBackdrop()
          Box(Modifier.fillMaxSize()) {
            FluidAskAriaHome(state, backdrop = glass)
            val send: (FluidAskAriaRequest) -> Unit = { sent = origin to it }
            if (single) {
              FluidAskAria(state, turn = data.turns.singleOrNull(), backdrop = glass, onSend = send, recovering = data.partial)
            } else {
              FluidAskAria(
                state, data.turns, glass, send, conversationKey = data.key, recovering = data.partial,
                onCopy = { copies++ }, onStop = { stops++ },
              )
            }
          }
        }
      }
    }
    settle()
    state.openField()
    settle()
  }

  private fun send(text: String): FluidAskAriaTurn {
    state.onPageInteraction()
    settle()
    state.openField()
    state.draft = text
    val request = checkNotNull(state.submit())
    settle()
    assertEquals(state.conversationKey to request, sent)
    return b.copy(id = request.id, question = request.text)
  }

  private fun confirm(partial: Boolean) {
    host()
    publish(a)
    val next = send("Seconda")
    if (partial) {
      publish(next, partial = true)
      assertNull(state.pending)
      assertEquals(listOf(a), state.earlier)
    }
    publish(done, next)
    assertEquals(next, state.turn)
    assertEquals(listOf(done), state.earlier)
    assertEquals(FluidAskAriaStage.Open, state.stage)
    compose.onNodeWithContentDescription("Risposta precedente").assertIsDisplayed()
    compose.onNodeWithText("Testo completo", substring = true).assertIsDisplayed()
  }

  @Test fun directConfirmation() = confirm(false)
  @Test fun partialConfirmation() = confirm(true)

  private fun pages(includeB: Boolean) {
    host()
    publish(a, b)
    val c = send("Terza")
    if (includeB) publish(b, c, partial = true) else publish(c, partial = true)
    assertNull(state.pending)
    assertEquals(c, state.turn)
    assertEquals(listOf(a, b), state.earlier)
    // Arriva prima la coda, poi il completamento di A e un nuovo aggiornamento di B.
    publish(done, partial = true)
    val revised = b.copy(status = "Aggiornata")
    publish(revised, c, partial = true)
    assertEquals(listOf(done, revised), state.earlier)
    assertEquals(c, state.turn)
    publish(done, revised, c)
    assertEquals(listOf(done, revised), state.earlier)
    assertEquals(c, state.turn)
  }

  @Test fun confirmCAlone() = pages(false)
  @Test fun confirmBAndC() = pages(true)

  @Test fun withdrawalIsEffectiveBeforeReleasingTheNewRequest() {
    host()
    publish(done, b)
    val c = send("Terza")
    publish(done)
    assertEquals(c.id, state.pending?.id)
    state.release(c.id)
    // Nessun fotogramma fra il rifiuto e la replica tardiva.
    publish(done, b.copy(state = FluidAriaState.Done, answer = "Tardiva", queued = false))
    assertEquals(done, state.turn)
    assertEquals("Terza", state.draft)
    assertTrue(state.earlier.isEmpty())
    compose.onNodeWithText("Tardiva").assertDoesNotExist()
  }

  @Test fun emptyOpeningStillRotatesRetiredIds() {
    host()
    publish(done)
    val first = state.conversationKey
    compose.onNodeWithTag(FluidAskAriaTags.Logo).performClick()
    publish()
    val second = state.conversationKey
    compose.onNodeWithTag(FluidAskAriaTags.Logo).performClick()
    settle()
    assertNotEquals(first, second)
    assertNotEquals(second, state.conversationKey)
    val fresh = done.copy(question = "Nuova", answer = "Attuale")
    publish(fresh)
    assertEquals(fresh, state.turn)
    flow.value = Delivery(first, listOf(done), false)
    settle()
    assertEquals(fresh, state.turn)
  }

  private fun confirmWithSuccessor(partial: Boolean) {
    state.openField()
    state.syncTurns(listOf(a, b), recovering = false)
    val request = checkNotNull(state.send("Terza"))
    val c = b.copy(id = request.id, question = request.text)
    val d = b.copy(id = "d", question = "Quarta")
    if (partial) state.syncTurns(listOf(c, d), recovering = true)
    else state.syncTurns(listOf(done, b, c, d), recovering = false)
    assertNull(state.pending)
    assertEquals(d, state.turn)
    assertEquals(listOf(if (partial) a else done, b, c), state.earlier)
    state.syncTurns(listOf(done, b), recovering = true)
    assertEquals(d, state.turn)
    assertEquals(listOf(done, b, c), state.earlier)
  }

  @Test fun acknowledgementDoesNotReorderACompleteListWithANewerTail() = confirmWithSuccessor(false)
  @Test fun acknowledgementDoesNotReorderAPartialListWithANewerTail() = confirmWithSuccessor(true)

  @Test fun overlappingPagesUseEachIdOnceAndKeepTheOrderOfKnownTurns() {
    state.openField()
    state.syncTurns(listOf(a, b), recovering = false)
    val request = checkNotNull(state.send("Terza"))
    val c = b.copy(id = request.id, question = request.text)
    val previous = done.copy(id = "old", question = "Precedente")
    state.syncTurns(listOf(c), recovering = true)
    state.syncTurns(listOf(b, c), recovering = true)
    state.syncTurns(listOf(previous, a, done), recovering = true)
    state.syncTurns(listOf(previous, done, b), recovering = true)
    assertEquals(c, state.turn)
    assertEquals(listOf(previous, done, b), state.earlier)
    state.syncTurns(listOf(previous, done, b, c), recovering = false)
    assertEquals(listOf(previous, done, b), state.earlier)
  }

  @Test fun singleTurnDoesNotTreatTheWaitingGapAsAWithdrawal() {
    host(single = true)
    publish(done)
    val next = send("Seconda")
    publish()
    assertEquals(next.id, state.pending?.id)
    assertEquals(done, state.accepted)
    publish(next, partial = true)
    assertNull(state.pending)
    assertEquals(next, state.turn)
    assertTrue(state.earlier.isEmpty())
    compose.onNodeWithContentDescription("Risposta precedente").assertDoesNotExist()
  }

  private val thinking = b.copy(queued = false, state = FluidAriaState.Thinking)
  private val finished = thinking.copy(state = FluidAriaState.Done, answer = "Risposta di B")

  private fun submitC(): FluidAskAriaTurn {
    state.draft = "Terza"
    val request = checkNotNull(state.submit())
    settle()
    assertEquals(state.conversationKey to request, sent)
    assertEquals(request, state.pending)
    return b.copy(id = request.id, question = request.text)
  }

  private fun visibleSurvivor(turn: FluidAskAriaTurn, draft: String) {
    assertNull(state.pending)
    assertEquals(draft, state.draft)
    assertEquals(turn, state.turn)
    assertEquals(listOf(done), state.earlier)
    assertEquals(turn.queued, pearl.sim.queued)
    assertEquals(turn.state, state.markState)
    if (draft.isNotEmpty()) {
      compose.onNodeWithTag(FluidAskAriaTags.Send).assertIsDisplayed()
      compose.onNodeWithTag(FluidAskAriaTags.Stop).assertDoesNotExist()
    } else if (turn.working) {
      compose.onNodeWithTag(FluidAskAriaTags.Stop).assertIsDisplayed()
      compose.onNodeWithTag(FluidAskAriaTags.Send).assertDoesNotExist()
    }
    compose.onNodeWithContentDescription("Risposta precedente").assertIsDisplayed().performClick()
    settle()
    compose.onNodeWithText(done.answer, substring = true).assertIsDisplayed()
    if (turn.finished) {
      compose.onNodeWithText(turn.answer, substring = true).assertIsDisplayed()
      compose.onNodeWithTag(FluidAskAriaTags.Copy).assertIsDisplayed().performClick()
      assertEquals(1, copies)
    } else compose.onNodeWithTag(FluidAskAriaTags.Copy).assertDoesNotExist()
    assertEquals(FluidAskAriaStage.Open, state.stage)
  }

  private enum class Exit { Direct, BeforeUpdate, Refused, NoDraft, Stop, Edited }

  private fun returnToB(exit: Exit, survivor: FluidAskAriaTurn, partial: Boolean = false, late: Boolean = false) {
    host()
    publish(a, b)
    val c = if (exit == Exit.Direct) null else submitC()
    if (exit == Exit.BeforeUpdate) state.release(checkNotNull(c).id)
    if (exit == Exit.Direct) state.draft = "Terza"
    publish(done, survivor, partial = partial)
    if (c != null && exit != Exit.BeforeUpdate) {
      assertEquals(c.id, state.pending?.id)
      if (exit == Exit.Edited) state.draft = "Bozza nuova"
      if (exit == Exit.Stop) compose.onNodeWithTag(FluidAskAriaTags.Stop).performClick()
      else state.release(c.id, restoreDraft = exit != Exit.NoDraft)
      assertEquals(FluidAskAriaStage.Open, state.stage)
      // Nessuna ricomposizione tra il rifiuto e l'eventuale replica tardiva.
      if (late) publish(done, survivor, c) else settle()
    }
    assertEquals(if (exit == Exit.Stop) 1 else 0, stops)
    val draft = when (exit) {
      Exit.Stop, Exit.NoDraft -> ""
      Exit.Edited -> "Bozza nuova"
      else -> "Terza"
    }
    // La superficie è sempre rimasta aperta. Nessuna riconsegna per riattivare B.
    visibleSurvivor(survivor, draft)
    if (!survivor.finished) {
      publish(done, finished)
      visibleSurvivor(finished, draft)
    }
  }

  @Test fun directWithSameDraft() = returnToB(Exit.Direct, thinking)
  @Test fun refuseBeforeThinking() = returnToB(Exit.BeforeUpdate, thinking)
  @Test fun refuseAfterThinking() = returnToB(Exit.Refused, thinking)
  @Test fun refuseAfterPartialThinking() = returnToB(Exit.Refused, thinking, partial = true)
  @Test fun queuedWithoutFurtherDelivery() = returnToB(Exit.Refused, b)
  @Test fun queuedWithLateRequestInSameFrame() = returnToB(Exit.Refused, b, late = true)
  @Test fun refuseWithoutRestoringText() = returnToB(Exit.NoDraft, thinking)
  @Test fun stopPendingOnSurface() = returnToB(Exit.Stop, b)
  @Test fun preserveNewDraft() = returnToB(Exit.Edited, b, partial = true)
  @Test fun finishedDuringPending() = returnToB(Exit.Refused, finished)

  @Test fun loneThinkingSurvivorResumesImmediatelyWithoutAnotherDelivery() {
    state.openField()
    state.syncTurns(listOf(b), recovering = false)
    val c = checkNotNull(state.send("Terza"))
    state.syncTurns(listOf(thinking), recovering = true)
    state.release(c.id)
    assertEquals(FluidAskAriaStage.Working, state.stage)
    assertEquals(thinking, state.turn)
    assertTrue(state.earlier.isEmpty())
    state.syncTurns(listOf(finished), recovering = false)
    assertEquals(FluidAskAriaStage.Open, state.stage)
  }

  private fun stayClosed(close: Boolean) {
    host()
    publish(a, b)
    val c = submitC()
    if (close) state.close() else state.onPageInteraction()
    settle()
    publish(done, thinking)
    state.release(c.id)
    settle()
    publish(done, finished)
    assertEquals(FluidAskAriaStage.Closed, state.stage)
    assertEquals("Terza", state.draft)
    compose.onNodeWithTag(FluidAskAriaTags.Copy).assertDoesNotExist()
  }

  @Test fun pageInteractionDuringPending() = stayClosed(false)
  @Test fun closeDuringPending() = stayClosed(true)

  @Test fun noSurvivorAfterWithdrawal() {
    host()
    publish(a, b)
    val c = submitC()
    publish()
    state.release(c.id)
    publish(done, b, c)
    assertEquals(FluidAskAriaStage.Field, state.stage)
    assertNull(state.turn)
    assertEquals("Terza", state.draft)
    compose.onNodeWithContentDescription("Risposta precedente").assertDoesNotExist()
  }

  private fun previousDuringRecovery(bridgeFirst: Boolean) {
    host()
    val second = finished.copy(answer = "Seconda risposta.\n\n".repeat(36))
    val third = finished.copy(id = "c", question = "Terza", answer = "Terza risposta.\n\n".repeat(36))
    val fourth = b.copy(id = "d", question = "Quarta")
    publish(done, third, fourth, partial = true)
    if (bridgeFirst) publish(second, third, fourth, partial = true)
    publish(done, second, partial = true)
    assertEquals(fourth, state.turn)
    if (!bridgeFirst) publish(second, third, fourth, partial = true)
    fun checkPrevious() {
      assertTrue(pearl.sim.queued)
      compose.onNodeWithContentDescription("Risposta precedente").performClick()
      repeat(3) { settle() }
      compose.onNodeWithText(third.question).assertIsDisplayed()
      compose.onNodeWithText(second.question).assertIsNotDisplayed()
      assertEquals(listOf(done, second, third), state.earlier)
      assertEquals(fourth, state.turn)
    }
    checkPrevious()
    publish(done, second, third, fourth, partial = true)
    checkPrevious()
    publish(done, second, third, fourth)
    checkPrevious()
  }

  @Test fun previousAfterOverlappingPages() = previousDuringRecovery(false)
  @Test fun previousAfterOverlappingPagesInReverse() = previousDuringRecovery(true)
}

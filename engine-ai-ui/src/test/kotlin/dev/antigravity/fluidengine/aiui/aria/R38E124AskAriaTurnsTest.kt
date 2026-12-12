package dev.antigravity.fluidengine.aiui.aria

import android.os.Looper
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.chat.FluidFollowAnswer
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h780dp-xhdpi")
class R38E124AskAriaTurnsTest {
  @get:Rule val compose = createComposeRule()
  private val state = FluidAskAriaState()
  private var turns by mutableStateOf(emptyList<FluidAskAriaTurn>())
  private var deliveryKey by mutableStateOf<String?>(null)
  private lateinit var pearl: AriaPearl

  private fun settle() {
    repeat(24) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun start() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        CompositionLocalProvider(
          LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
          LocalAriaPearlProbe provides { pearl = it },
        ) {
          val backdrop = rememberGlassBackdrop()
          Box(Modifier.fillMaxSize()) {
            FluidAskAriaHome(state, backdrop = backdrop)
            FluidAskAria(
              state, turns = turns, backdrop = backdrop, conversationKey = deliveryKey ?: state.conversationKey,
              onStop = { turns = turns.dropLast(1) },
              onSend = { turns = turns + FluidAskAriaTurn(it.id, it.text, FluidAriaState.Thinking, queued = turns.isNotEmpty()) },
            )
          }
        }
      }
    }
    settle()
    state.openField()
    state.draft = "Prima domanda"
    state.submit()
    settle()
    state.onPageInteraction()
    settle()
    assertFalse(state.isOpen)
    state.openField()
    state.draft = "Seconda domanda"
    state.submit()
    settle()
    assertEquals(2, turns.size)
  }

  @Test fun previousAnswerArrivingWhileQueuedIsStillReadable() {
    start()
    turns = listOf(turns[0].copy(state = FluidAriaState.Done, answer = "Prima risposta"), turns[1])
    settle()
    compose.onNodeWithText("Prima risposta", substring = true).assertExists()
    compose.onNodeWithText("In coda").assertExists()
    turns = listOf(turns[0], turns[1].copy(queued = false, state = FluidAriaState.Done, answer = "Seconda risposta"))
    settle()
    compose.onNodeWithText("Prima risposta", substring = true).assertExists()
    compose.onNodeWithText("Seconda risposta", substring = true).assertExists()
    compose.onNodeWithText("Prima domanda").assertExists()
    compose.onNodeWithText("Seconda domanda").assertExists()
    compose.onNodeWithTag(FluidAskAriaTags.Logo).performClick()
    settle()
    assertEquals(FluidAskAriaStage.Field, state.stage)
    compose.onNodeWithText("Prima risposta", substring = true).assertDoesNotExist()
  }

  @Test fun previousAnswerCanBeRecalledWhileWriting() {
    start()
    turns = listOf(turns[0].copy(state = FluidAriaState.Done, answer = "Prima risposta"),
      turns[1].copy(queued = false, state = FluidAriaState.Answering, answer = "Frase nella risposta lunga.\n\n".repeat(36)))
    settle()
    settle()
    val body = compose.onNodeWithTag(FluidAskAriaTags.AnswerText, useUnmergedTree = true).fetchSemanticsNode()
    assertTrue("La risposta deve essere più alta della finestra: ${body.size}", body.size.height > 1560)
    compose.onNodeWithText("Prima domanda").assertIsNotDisplayed()
    compose.onNodeWithContentDescription("Risposta precedente").performClick()
    settle()
    settle()
    compose.onNodeWithText("Prima domanda").assertIsDisplayed()
    turns = listOf(turns[0], turns[1].copy(answer = turns[1].answer + " Ancora testo."))
    settle()
    compose.onNodeWithText("Prima domanda").assertIsDisplayed()
  }

  @Test
  @Config(qualifiers = "en-rUS-w360dp-h780dp-xhdpi")
  fun queuedAtHomeAndWhenReopened() {
    start()
    compose.onNodeWithText("Queued").assertExists()
    state.onPageInteraction()
    settle()
    val home = compose.onNodeWithTag(FluidAskAriaTags.Home)
    assertEquals("Aria, question queued", home.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
    assertTrue(pearl.sim.queued)
    home.performClick()
    settle()
    compose.onNodeWithText("Queued").assertExists()
    compose.onNodeWithText("Prima domanda").assertExists()
  }

  @Test fun queuedHasItsOwnStillPoseAndWords() {
    start()
    assertNotEquals(FluidAriaState.Thinking, state.markState)
    compose.onNodeWithText("In coda").assertExists()
    assertTrue(pearl.sim.still)
    assertTrue(pearl.sim.queued)
    assertTrue(pearl.sim.settled())
    assertEquals(pearl.sim.p[AriaY], pearl.sim.p[AriaChannels + AriaY], 0f)
    assertEquals(pearl.sim.p[AriaY], pearl.sim.p[2 * AriaChannels + AriaY], 0f)
    turns = listOf(turns[0], turns[1].copy(queued = false, state = FluidAriaState.Answering, answer = "Nuova"))
    settle()
    compose.onNodeWithText("In coda").assertDoesNotExist()
    assertEquals(FluidAriaState.Answering, state.markState)
    assertFalse(pearl.sim.queued)
  }

  @Test fun stopPromotesTheRemainingTurnAndRejectsLateUpdates() {
    start()
    val cancelled = turns.last()
    settle()
    compose.onNodeWithTag(FluidAskAriaTags.Stop).performClick()
    settle()
    assertEquals(1, turns.size)
    turns = listOf(turns.first().copy(state = FluidAriaState.Done, answer = "Quella rimasta"))
    settle()
    compose.onNodeWithText("In coda").assertDoesNotExist()
    compose.onNodeWithText("Quella rimasta", substring = true).assertIsDisplayed()
    turns = turns + cancelled
    settle()
    compose.onNodeWithText("In coda").assertDoesNotExist()
    assertEquals(turns.first(), state.turn)
  }

  @Test fun removeThirdThenSecondEvenAfterRecovery() {
    start()
    val all = turns + FluidAskAriaTurn("terza", "Terza", FluidAriaState.UsingTools, queued = true)
    turns = all
    settle()
    state.syncTurns(all.take(2), recovering = false)
    assertEquals(all[1], state.turn)
    val back = FluidAskAriaState()
    back.syncTurns(emptyList(), recovering = true)
    back.syncTurns(all, recovering = false)
    back.syncTurns(all.take(2), recovering = false)
    assertEquals(all[1], back.turn)
    back.syncTurns(all.take(1), recovering = false)
    assertEquals(all[0], back.turn)
    back.openField()
    back.newChat()
    back.syncTurns(all, recovering = false)
    assertEquals(null, back.turn)
  }

  @Test fun finalBlockWhileQueuedFollowsUnlessReading() {
    start()
    val first = turns.first().copy(state = FluidAriaState.Done, answer = "Paragrafo.\n\n".repeat(32))
    turns = listOf(first, turns.last())
    settle()
    settle()
    compose.onNodeWithText("In coda").assertIsDisplayed()
    compose.onNodeWithContentDescription("Risposta precedente").performClick()
    settle()
    settle()
    turns = listOf(first.copy(answer = first.answer + "Altro.\n\n".repeat(12)), turns.last())
    settle()
    compose.onNodeWithText("Prima domanda").assertIsDisplayed()
  }

  @Test fun recoveredListDropsTwoIdsAndRefusesAPendingSend() {
    val a = FluidAskAriaTurn("a", "Prima", FluidAriaState.Done, answer = "Una risposta")
    val b = FluidAskAriaTurn("b", "Seconda", FluidAriaState.UsingTools, queued = true)
    val c = b.copy(id = "c", question = "Terza")
    state.openField()
    state.syncTurns(listOf(a, b, c), recovering = false)
    state.syncTurns(listOf(a), recovering = true)
    assertEquals(c, state.turn)
    state.syncTurns(listOf(a), recovering = false)
    assertEquals(a, state.turn)
    val refused = checkNotNull(state.send("Rifiutata"))
    state.release(refused.id)
    assertEquals(a, state.turn)
    assertEquals("Rifiutata", state.draft)
    state.syncTurns(listOf(a, b.copy(id = refused.id)), recovering = false)
    state.syncTurns(listOf(a, b), recovering = false)
    assertEquals(a, state.turn)
  }

  @Test fun retiredTurnCannotReappearInTheMiddleOrAfterNewChat() {
    start()
    settle()
    val a = turns.first()
    val b = turns.last()
    compose.onNodeWithTag(FluidAskAriaTags.Stop).performClick()
    settle()
    val c = b.copy(id = "c", question = "Terza")
    turns = listOf(a, c)
    settle()
    turns = listOf(a, b.copy(queued = false, state = FluidAriaState.Done, answer = "Ritirata"), c)
    settle()
    compose.onNodeWithText("Ritirata", substring = true).assertDoesNotExist()
    assertEquals(listOf(a), state.earlier)
    state.newChat()
    turns = emptyList()
    settle()
    state.draft = "Nuova domanda"
    state.submit()
    settle()
    val fresh = turns.single()
    turns = listOf(a, b, c, fresh)
    settle()
    assertTrue(state.earlier.isEmpty())
    assertEquals(fresh, state.turn)
  }

  @Test fun partialRecoveryThenReplacementOfAnInteriorId() {
    val (a, b, c, d) = (1..4).map { FluidAskAriaTurn("$it", "Q$it", FluidAriaState.Done) }
    state.syncTurns(listOf(a, b, c), recovering = false)
    state.syncTurns(listOf(c), recovering = true)
    assertEquals(listOf(a, b), state.earlier)
    state.syncTurns(listOf(a, c, d), recovering = false)
    state.syncTurns(listOf(a, b.copy(answer = "Tardiva")), recovering = false)
    assertEquals(d, state.turn)
    assertEquals(listOf(a, c), state.earlier)
    state.syncTurns(listOf(a, b, c, d.copy(answer = "Aggiornata")), recovering = false)
    assertEquals(listOf(a, c), state.earlier)
    assertEquals("Aggiornata", state.turn?.answer)
    state.syncTurns(listOf(a, c), recovering = false)
    assertEquals(c, state.turn)
  }

  @Test fun newChatRejectsEveryIdOfALongConversation() {
    state.openField()
    val old = (1..48).map { FluidAskAriaTurn("$it", "Q$it", FluidAriaState.Done, answer = "A$it") }
    state.syncTurns(old, recovering = false)
    state.newChat()
    state.syncTurns(emptyList(), recovering = false)
    for (late in old) {
      state.syncTurns(listOf(late), recovering = false)
      assertEquals(null, state.turn)
    }
    val fresh = old.first().copy(id = "new")
    state.syncTurns(old + fresh, recovering = false)
    assertEquals(fresh, state.turn)
    assertTrue(state.earlier.isEmpty())
  }

  @Test fun firstCompletesAsSecondStartsThinking() {
    start()
    turns = listOf(turns.first().copy(state = FluidAriaState.Done, answer = "Fine.\n\n".repeat(36)),
      turns.last().copy(queued = false, state = FluidAriaState.Thinking))
    settle()
    settle()
    compose.onNodeWithText("Seconda domanda").assertIsDisplayed()
    compose.onNodeWithContentDescription("Risposta precedente").performClick()
    settle()
    settle()
    turns = listOf(turns.first(), turns.last().copy(state = FluidAriaState.Answering, answer = "Nuova.\n\n".repeat(20)))
    settle()
    compose.onNodeWithText("Prima domanda").assertIsDisplayed()
  }

  private fun columnDuringSpring(forward: Boolean) {
    val column = ScrollState(0)
    var height by mutableStateOf(200.dp)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(1f)) {
        Column(Modifier.height(240.dp).verticalScroll(column)) { Spacer(Modifier.height(height)) }
        FluidFollowAnswer(column, true)
      }
    }
    settle()
    height = 900.dp
    repeat(14) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    assertTrue(column.isScrollInProgress)
    if (forward) {
      assertEquals(420f, column.dispatchRawDelta(420f), 1f)
      var previous = column.value
      repeat(70) {
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeByFrame()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        assertTrue("La molla arretra da $previous a ${column.value}", column.value >= previous)
        previous = column.value
      }
      assertEquals(column.maxValue, column.value)
      assertFalse(column.isScrollInProgress)
      return
    }
    assertEquals(-40f, column.dispatchRawDelta(-40f), 1f)
    val held = column.value
    settle()
    height += 90.dp
    settle()
    settle()
    assertEquals(held, column.value)
    assertFalse(column.isScrollInProgress)
    column.dispatchRawDelta(column.maxValue.toFloat())
    settle()
    height += 90.dp
    settle()
    settle()
    settle()
    assertEquals(column.maxValue, column.value)
  }

  @Test fun previousGenerationCannotReplaceTheCurrentConversationWithAnUnseenId() {
    start()
    val old = state.conversationKey
    state.newChat()
    turns = listOf(FluidAskAriaTurn("intermedia", "Intermedia", FluidAriaState.Done))
    settle()
    state.newChat()
    val current = state.conversationKey
    assertNotEquals(old, current)
    turns = listOf(FluidAskAriaTurn("nuova", "Terza", FluidAriaState.Done, answer = "Attuale"))
    deliveryKey = current
    settle()
    compose.onNodeWithText("Attuale").assertIsDisplayed()
    deliveryKey = old
    turns = listOf(FluidAskAriaTurn("mai visto", "Vecchia", FluidAriaState.Done, answer = "Scaduta"))
    settle()
    compose.onNodeWithText("Scaduta").assertDoesNotExist()
    compose.onNodeWithText("Attuale").assertIsDisplayed()
    val restored = FluidAskAriaState()
    restored.syncTurns(turns, recovering = false, key = current)
    assertEquals(null, restored.turn)
  }

  @Test fun rawDeltaDuringTheAnswerSpringHasPriority() = columnDuringSpring(forward = false)
  @Test fun forwardDeltaDuringTheAnswerSpringNeverReverses() = columnDuringSpring(forward = true)
}

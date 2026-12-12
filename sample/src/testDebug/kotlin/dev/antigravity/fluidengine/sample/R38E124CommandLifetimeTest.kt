package dev.antigravity.fluidengine.sample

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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import dev.antigravity.fluidengine.aiui.aria.FluidAriaState
import dev.antigravity.fluidengine.aiui.aria.FluidAskAria
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaHome
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaStage
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaState
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaTags
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaTurn
import dev.antigravity.fluidengine.aiui.aria.rememberFluidAskAriaState
import dev.antigravity.fluidengine.foundation.EngineSettings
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

/** Il modello sopravvive al pannello. La callback dell'app usa direttamente l'ultimo turno. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h780dp-xhdpi")
class R38E124CommandLifetimeTest {
  @get:Rule val ui = createComposeRule()
  private var registry by mutableStateOf(SaveableStateRegistry(null) { true })
  private var mounted by mutableStateOf(true)
  private var rows by mutableStateOf(emptyList<FluidAskAriaTurn>())
  private val calls = mutableListOf<String>()
  private lateinit var state: FluidAskAriaState
  private val tags = FluidAskAriaTags
  private val a = FluidAskAriaTurn("a", "Alfa", FluidAriaState.Done, answer = "Testo Alfa")
  private val b = FluidAskAriaTurn("b", "Beta", FluidAriaState.Thinking)
  private val error = b.copy(state = FluidAriaState.Error, error = "Rete assente", retryable = true)

  private fun advance(frames: Int = 65) {
    repeat(frames) {
      Snapshot.sendApplyNotifications()
      ui.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun start(frozen: Boolean = false) {
    ui.mainClock.autoAdvance = false
    ui.setContent {
      FluidTheme(settings = EngineSettings()) {
        CompositionLocalProvider(LocalSaveableStateRegistry provides registry) {
          if (mounted) Box(Modifier.fillMaxSize()) {
            val current = rememberFluidAskAriaState()
            SideEffect { state = current }
            val glass = rememberGlassBackdrop()
            val id = rows.lastOrNull()?.id
            fun record(name: String) {
              calls.add(name + "/" + if (frozen) id else rows.lastOrNull()?.id)
            }
            FluidAskAriaHome(current, backdrop = glass)
            FluidAskAria(current, rows, glass, onSend = {}, conversationKey = current.conversationKey,
              onStop = { record(tags.Stop); rows = rows.dropLast(1) },
              onCopy = { record(tags.Copy) }, onContinue = { record(tags.Continue) },
              onClose = { record(tags.Close) }, onNewChat = {}, onRetry = { record(tags.Retry) })
          }
        }
      }
    }
    advance()
    state.openField()
    advance()
  }

  private fun recreate(next: List<FluidAskAriaTurn>) {
    val old = state
    val bundle = registry.performSave()
    mounted = false
    advance(7)
    registry = SaveableStateRegistry(bundle) { true }
    rows = next
    mounted = true
    advance(100)
    assertNotSame(old, state)
    assertNotEquals(old.conversationKey, state.conversationKey)
  }

  private fun switch(action: String, contact: Boolean = false, same: Boolean = false, frozen: Boolean = false) {
    start(frozen)
    val beta = when (action) {
      tags.Stop -> b
      tags.Retry -> error.copy(answer = "Testo Beta")
      else -> b.copy(state = FluidAriaState.Done, answer = "Testo Beta")
    }
    rows = listOf(a, beta)
    advance()
    val old = state
    val node = ui.onNodeWithTag(action).assertIsDisplayed().fetchSemanticsNode()
    val command = checkNotNull(node.config[SemanticsActions.OnClick].action)
    if (contact) ui.onRoot().performTouchInput { down(node.boundsInRoot.center) }
    val delta = if (same) beta else beta.copy(id = "d", question = "Delta", answer = if (action == tags.Stop) "" else "Testo Delta")
    recreate(listOf(a, delta))
    val target = ui.onNodeWithTag(action).assertIsDisplayed().fetchSemanticsNode()
    if (action != tags.Stop) ui.onNodeWithText(delta.answer, substring = true).assertIsDisplayed()
    if (contact) ui.onRoot().performTouchInput { up() } else command()
    advance()
    assertEquals(emptyList<String>(), calls)
    assertEquals(listOf(a, delta), rows)
    assertEquals(FluidAskAriaStage.Open, old.stage)
    assertEquals(FluidAskAriaStage.Open, state.stage)
    ui.onRoot().performTouchInput { click(target.boundsInRoot.center) }
    advance()
    if (action == tags.Reduce) assertEquals(FluidAskAriaStage.Brief, state.stage)
    else assertEquals(listOf(action + "/" + delta.id), calls)
  }

  @Test fun oldStop() = switch(tags.Stop)
  @Test fun oldCopy() = switch(tags.Copy)
  @Test fun oldContinue() = switch(tags.Continue)
  @Test fun oldRetry() = switch(tags.Retry)
  @Test fun oldClose() = switch(tags.Close)
  @Test fun oldReduce() = switch(tags.Reduce)
  @Test fun oldCopySameLogicalId() = switch(tags.Copy, same = true)
  @Test fun oldCopyCapturesBeta() = switch(tags.Copy, frozen = true)
  @Test fun stopContact() = switch(tags.Stop, contact = true)
  @Test fun retryContact() = switch(tags.Retry, contact = true)

  private fun pill(direct: Boolean, same: Boolean = false) {
    start()
    rows = listOf(b)
    advance()
    rows = listOf(error)
    advance()
    assertEquals(FluidAskAriaStage.Working, state.stage)
    val old = checkNotNull(ui.onNodeWithTag(tags.Retry).assertIsDisplayed()
      .fetchSemanticsNode().config[SemanticsActions.OnClick].action)
    if (!same) {
      if (!direct) {
        rows = listOf(b.copy(id = "d", question = "Delta"))
        advance(3)
      }
      rows = listOf(error.copy(id = "d", question = "Delta"))
      advance(95)
    }
    old()
    advance()
    if (!same) {
      assertTrue(calls.isEmpty())
      ui.onNodeWithTag(tags.Retry).assertIsDisplayed().performClick()
    }
    assertEquals(listOf(tags.Retry + "/" + if (same) "b" else "d"), calls)
  }

  @Test fun pillRetryAfterThinking() = pill(false)
  @Test fun pillRetryAfterDirectChange() = pill(true)
  @Test fun pillRetryStillValid() = pill(true, same = true)

  @Test fun retryNoLongerOffered() {
    start()
    rows = listOf(b)
    advance()
    rows = listOf(error)
    advance()
    val old = checkNotNull(ui.onNodeWithTag(tags.Retry).fetchSemanticsNode().config[SemanticsActions.OnClick].action)
    rows = listOf(error.copy(retryable = false))
    advance()
    ui.onNodeWithTag(tags.Retry).assertDoesNotExist()
    old()
    assertTrue(calls.isEmpty())
  }
}

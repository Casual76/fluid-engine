package dev.antigravity.fluidengine.sample.r40b3

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.ai.orchestrator.AskMode
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.MicLevel
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.overlay.FluidAssistantActions
import dev.antigravity.fluidengine.aiui.overlay.FluidAssistantDock
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidKeyboardBar
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R40-B3 · n. 16 · `FluidKeyboardBar` e `FluidAssistantDock`:
 * - `FluidKeyboardBar(context = "x", alwaysVisible = on, ...)`: entrata `false -> true` e uscita `true -> false`
 *   animate su più fotogrammi (non scatto 100% in 1 frame), 0 fotogrammi a riposo, rispetto movimento ridotto;
 * - `FluidAssistantDock`: `Transcribing -> Done(...)` espande dolcemente il corpo su più fotogrammi, `Answering`
 *   anima l'arrivo delle prime parole (`animateFirst`), 0 fotogrammi a riposo, rispetto movimento ridotto.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h800dp-port-xhdpi")
class R40B3KeyboardAndDockMotionTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  @Test fun keyboardBarAnimatesEnterAndExitSmoothlyAndIdlesAtZeroFrames() {
    var on by mutableStateOf(false)
    var draws = 0
    lateinit var view: View
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }, systemBars = false) {
        Box(Modifier.fillMaxSize().drawWithContent { draws++; drawContent() }) {
          FluidKeyboardBar(context = "x", alwaysVisible = on, toolbar = {
            button("ok", FluidIcons.Check, "Ok", {})
          })
        }
      }
    }
    compose.stepFrames(20)
    compose.assertIdleZeroFrames("FluidKeyboardBar hidden idle", view, { draws })

    val enter = compose.profile(view, frames = 40) { on = true }
    assertSmoothMotion("FluidKeyboardBar false->true enter", enter, minActiveFrames = 5)
    compose.stepFrames(30)
    compose.assertIdleZeroFrames("FluidKeyboardBar visible idle", view, { draws })

    val exit = compose.profile(view, frames = 40) { on = false }
    assertSmoothMotion("FluidKeyboardBar true->false exit", exit, minActiveFrames = 4)
    compose.stepFrames(30)
    compose.assertIdleZeroFrames("FluidKeyboardBar hidden after exit idle", view, { draws })
  }

  @Test fun keyboardBarRespectsReducedMotion() {
    var on by mutableStateOf(false)
    lateinit var view: View
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }, systemBars = false) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          Box(Modifier.fillMaxSize()) {
            FluidKeyboardBar(context = "x", alwaysVisible = on, toolbar = {
              button("ok", FluidIcons.Check, "Ok", {})
            })
          }
        }
      }
    }
    compose.stepFrames(15)
    val enter = compose.profile(view, frames = 15) { on = true }
    assertInstantMotion("FluidKeyboardBar reduced enter", enter)
    val exit = compose.profile(view, frames = 15) { on = false }
    assertInstantMotion("FluidKeyboardBar reduced exit", exit)
  }

  @Test fun assistantDockExpandsBodySmoothlyOnTranscribingToDoneAndIdlesAtZeroFrames() {
    var state by mutableStateOf<AssistantState>(AssistantState.Transcribing)
    var draws = 0
    val heights = mutableListOf<Int>()
    lateinit var view: View
    val done = AssistantState.Done(
      question = "Che tempo fa?",
      answer = "Domani c'è il sole su tutta la pianura con vento debole e massime intorno a ventiquattro gradi.",
      chips = emptyList(),
      provider = ProviderId.GEMINI,
      mode = AskMode.TEXT,
      usage = null,
      toolsUsed = emptyList(),
      durationMillis = 400,
    )
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }, systemBars = false) {
        val backdrop = rememberGlassBackdrop()
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
          FluidAssistantDock(
            state = state,
            micLevel = MicLevel(0f, speaking = false),
            pending = null,
            backdrop = backdrop,
            actions = FluidAssistantActions(onAskText = {}, onAskVoice = {}),
            announceAnswer = false,
            modifier = Modifier
              .fillMaxWidth()
              .onSizeChanged { heights += it.height }
              .drawWithContent { draws++; drawContent() },
          )
        }
      }
    }
    compose.stepFrames(25)
    val beforeHeight = heights.last()
    heights.clear()

    val motion = compose.profile(view, frames = 45) { state = done }
    assertSmoothMotion("FluidAssistantDock Transcribing->Done", motion, minActiveFrames = 5)
    val afterHeight = heights.lastOrNull() ?: beforeHeight
    assertTrue("il dock deve crescere ($beforeHeight -> $afterHeight)", afterHeight > beforeHeight)
    val intermediateHeights = heights.distinct().filter { it in (beforeHeight + 1) until afterHeight }
    assertTrue("servono altezze intermedie durante l'espansione: $heights", intermediateHeights.size >= 3)

    compose.stepFrames(35)
    compose.assertIdleZeroFrames("FluidAssistantDock Done idle", view, { draws })
  }

  @Test fun assistantDockAnimatesFirstStreamingWords() {
    var state by mutableStateOf<AssistantState>(AssistantState.Transcribing)
    var draws = 0
    lateinit var view: View
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }, systemBars = false) {
        val backdrop = rememberGlassBackdrop()
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
          FluidAssistantDock(
            state = state,
            micLevel = MicLevel(0f, speaking = false),
            pending = null,
            backdrop = backdrop,
            actions = FluidAssistantActions(onAskText = {}, onAskVoice = {}),
            announceAnswer = false,
            modifier = Modifier.fillMaxWidth().drawWithContent { draws++; drawContent() },
          )
        }
      }
    }
    compose.stepFrames(25)
    // Prima arriva un primo testo in streaming (Answering): le prime parole si rivelano gradualmente (`animateFirst = true`)
    // mentre il corpo si espande dolcemente.
    val answering = AssistantState.Answering(
      question = "Che tempo fa?",
      partial = "Domani ci sarà il sole su quasi tutta la penisola con venti deboli e mare calmo.",
      provider = ProviderId.GEMINI,
    )
    val motion = compose.profile(view, frames = 50) { state = answering }
    assertSmoothMotion("FluidAssistantDock Answering animateFirst", motion, minActiveFrames = 6)
    compose.stepFrames(60)
    compose.assertIdleZeroFrames("FluidAssistantDock Answering settled idle", view, { draws })
  }

  @Test fun assistantDockRespectsReducedMotion() {
    var state by mutableStateOf<AssistantState>(AssistantState.Transcribing)
    val heights = mutableListOf<Int>()
    lateinit var view: View
    val done = AssistantState.Done(
      question = "Che tempo fa?",
      answer = "Domani c'è il sole su tutta la pianura con vento debole e massime intorno a ventiquattro gradi.",
      chips = emptyList(),
      provider = ProviderId.GEMINI,
      mode = AskMode.TEXT,
      usage = null,
      toolsUsed = emptyList(),
      durationMillis = 400,
    )
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }, systemBars = false) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          val backdrop = rememberGlassBackdrop()
          Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            FluidAssistantDock(
              state = state,
              micLevel = MicLevel(0f, speaking = false),
              pending = null,
              backdrop = backdrop,
              actions = FluidAssistantActions(onAskText = {}, onAskVoice = {}),
              announceAnswer = false,
              modifier = Modifier.fillMaxWidth().onSizeChanged { heights += it.height },
            )
          }
        }
      }
    }
    compose.stepFrames(20)
    val beforeHeight = heights.last()
    heights.clear()
    val reducedMotion = compose.profile(view, frames = 15) { state = done }
    val afterHeight = heights.lastOrNull() ?: beforeHeight
    assertTrue("il dock deve crescere ($beforeHeight -> $afterHeight)", afterHeight > beforeHeight)
    // Con movimento ridotto: nessun'altezza intermedia e nessun fotogramma animato residuo dopo l'assestamento del vetro (<= 2 frame).
    val intermediateHeights = heights.distinct().filter { it in (beforeHeight + 1) until afterHeight }
    assertTrue("nessuna altezza intermedia con movimento ridotto: $heights", intermediateHeights.isEmpty())
    val trailingDiff = reducedMotion.deltas.drop(2).sum()
    assertTrue("nessun fotogramma residuo con movimento ridotto ($reducedMotion)", trailingDiff == 0L)
  }
}

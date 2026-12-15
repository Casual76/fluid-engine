package dev.antigravity.fluidengine.wear.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performRotaryScrollInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicyProvider
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEngine
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.antigravity.fluidengine.wear.testing.FluidWearCapture
import dev.antigravity.fluidengine.wear.theme.FluidWearTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w192dp-h192dp-round-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R39FW22RefreshTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private var calls = 0
  private var refreshing by mutableStateOf(false)
  private val events = mutableListOf<FluidHapticEvent>()
  private val haptics = object : FluidHaptics {
    override val engine = FluidHapticEngine.Composition
    override fun play(event: FluidHapticEvent) { events += event }
  }
  private val list get() = compose.onNode(hasScrollAction())
  private val busy get() = compose.onNode(SemanticsMatcher.expectValue(
    SemanticsProperties.StateDescription, "Aggiornamento in corso",
  ))

  private fun show(reduced: Boolean = false, enabled: Boolean = true, initialItem: Int = -1) {
    val refresh: () -> Unit = { calls++; refreshing = true }
    compose.setContent {
      FluidWearTheme {
        FluidMotionPolicyProvider(FluidMotionPolicy(durationScale = if (reduced) 0f else 1f)) {
          CompositionLocalProvider(LocalFluidHaptics provides haptics) {
            FluidWearList(null, state = rememberFluidWearListState(initialItem),
              onRefresh = if (enabled) refresh else null, refreshing = refreshing) {
              items((1..25).toList()) { Box(Modifier.fillMaxWidth().height(40.dp)) }
            }
          }
        }
      }
    }
    compose.waitForIdle()
  }

  private fun finger() {
    list.performTouchInput {
      swipe(Offset(center.x, height * 0.3f), Offset(center.x, height * 0.45f), 250)
    }
    compose.waitForIdle()
    assertEquals(0, calls)
    assertTrue(events.isEmpty())
    list.performTouchInput {
      down(Offset(center.x, height * 0.22f))
      moveTo(Offset(center.x, height * 0.78f), 100)
    }
    compose.waitForIdle()
    assertEquals(0, calls)
    list.performTouchInput { up() }
    busy.assertExists()
    assertEquals(1, calls)
    assertEquals(listOf(FluidHapticEvent.Threshold), events)
    compose.runOnIdle { refreshing = false }
    busy.assertDoesNotExist()
  }

  private fun crown() {
    list.performRotaryScrollInput { rotateToScrollVertically(-10.dp.toPx()) }
    compose.mainClock.advanceTimeBy(400)
    assertEquals(0, calls)
    assertTrue(events.isEmpty())
    list.performRotaryScrollInput {
      repeat(3) { rotateToScrollVertically(-24.dp.toPx()) }
    }
    compose.mainClock.advanceTimeBy(400)
    busy.assertExists()
    assertEquals(1, calls)
    assertEquals(listOf(FluidHapticEvent.Threshold), events)
    list.performRotaryScrollInput { rotateToScrollVertically(-80.dp.toPx()) }
    compose.mainClock.advanceTimeBy(400)
    assertEquals(1, calls)
  }

  @Test fun dito192() { show(); finger() }
  @Test fun ghiera192() { show(); crown() }
  @Test @Config(qualifiers = "it-w225dp-h225dp-round-xhdpi")
  fun dito225ConMovimentoRidotto() { show(reduced = true); finger() }
  @Test @Config(qualifiers = "it-w225dp-h225dp-round-xhdpi")
  fun ghiera225ConMovimentoRidotto() { show(reduced = true); crown() }

  @Test fun azioneTalkBackUnaVoltaFinoAllaRicevuta() {
    show()
    val action = list.fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == "Aggiorna" }
    compose.runOnIdle { assertTrue(action.action()) }
    busy.assertExists()
    assertEquals(1, calls)
    compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)).assertDoesNotExist()
  }

  @Test fun senzaCallbackNessunaAzione() {
    show(enabled = false)
    compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)).assertDoesNotExist()
    busy.assertDoesNotExist()
  }

  @Test fun lontanoDallaCimaLaGhieraScorre() {
    show(initialItem = 12)
    list.performRotaryScrollInput { rotateToScrollVertically(-70.dp.toPx()) }
    compose.mainClock.advanceTimeBy(600)
    assertEquals(0, calls)
    busy.assertDoesNotExist()
  }

  @Test @Config(qualifiers = "en-w225dp-h225dp-round-xhdpi")
  fun talkBackInInglese() {
    show()
    val action = list.fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == "Refresh" }
    compose.runOnIdle { assertTrue(action.action()) }
    compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Refreshing")).assertExists()
    assertEquals(1, calls)
  }

  @Test fun ghieraAScattiContaTreEventi() {
    shadowOf(RuntimeEnvironment.getApplication().packageManager).setSystemFeature("android.hardware.rotaryencoder.lowres", true)
    show()
    list.performRotaryScrollInput { repeat(2) { rotateToScrollVertically(-60.dp.toPx()) } }
    compose.mainClock.advanceTimeBy(400)
    assertEquals(0, calls)
    list.performRotaryScrollInput { repeat(3) { rotateToScrollVertically(-1.dp.toPx()) } }
    compose.mainClock.advanceTimeBy(400)
    busy.assertExists()
    assertEquals(1, calls)
  }

  @Test fun arcoVisibileSoloInAltoFinoAllaRicevuta() {
    show()
    val window = compose.activity.window
    val before = FluidWearCapture.round(window)
    compose.runOnIdle { refreshing = true }
    busy.assertExists()
    val waiting = FluidWearCapture.round(window)
    val d = waiting.width
    fun changes(xRange: IntRange, yRange: IntRange) = yRange.sumOf { y ->
      xRange.count { x -> before.getPixel(x, y) != waiting.getPixel(x, y) }
    }
    assertTrue("arco in alto", changes(d / 4 until 3 * d / 4, 0 until d / 6) > 100)
    assertEquals("lato dell'indicatore", 0, changes(9 * d / 10 until d, d / 3 until 2 * d / 3))
    compose.runOnIdle { refreshing = false }
    busy.assertDoesNotExist()
    val after = FluidWearCapture.round(window)
    assertEquals(before.getPixel(d / 2, 4), after.getPixel(d / 2, 4))
  }

  @Test fun elencoConAggiornamentoFacoltativoInCoda() {
    val type = Class.forName("dev.antigravity.fluidengine.wear.components.FluidWearListKt")
    val int = Int::class.javaPrimitiveType
    type.getMethod(
      "FluidWearList", String::class.java, Modifier::class.java, Function1::class.java,
      TransformingLazyColumnState::class.java, Function0::class.java, Boolean::class.javaPrimitiveType,
      Composer::class.java, int, int,
    )
  }
}

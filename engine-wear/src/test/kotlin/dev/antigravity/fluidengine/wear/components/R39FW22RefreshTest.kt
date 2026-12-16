package dev.antigravity.fluidengine.wear.components

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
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
  private lateinit var listState: TransformingLazyColumnState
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

  private fun show(reduced: Boolean = false, enabled: Boolean = true, initialItem: Int = -1, bezel: Boolean = true) {
    val refresh: () -> Unit = { calls++; refreshing = true }
    compose.setContent {
      FluidWearTheme {
        FluidMotionPolicyProvider(FluidMotionPolicy(durationScale = if (reduced) 0f else 1f)) {
          CompositionLocalProvider(LocalFluidHaptics provides haptics) {
            listState = rememberFluidWearListState(initialItem)
            FluidWearList(null, state = listState,
              onRefresh = if (enabled) refresh else null, refreshing = refreshing, refreshFromBezel = bezel) {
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

  @Test fun ditoAncheSenzaAggiornamentoDallaGhiera() { show(bezel = false); finger() }
  @Test fun azioneTalkBackAncheSenzaAggiornamentoDallaGhiera() { show(bezel = false); talkBack() }
  @Test fun azioneTalkBackUnaVoltaFinoAllaRicevuta() { show(); talkBack() }

  private fun talkBack() {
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

  private fun watch(initialItem: Int = -1) {
    shadowOf(RuntimeEnvironment.getApplication().packageManager).setSystemFeature("android.hardware.rotaryencoder.lowres", false)
    show(initialItem = initialItem)
    compose.mainClock.autoAdvance = false
  }

  // Il Watch 7 invia AXIS_SCROLL = 1. La conversione in pixel la fa la vista Android di Compose.
  private fun detent(amount: Float = 1f) {
    compose.runOnUiThread {
      val now = SystemClock.uptimeMillis()
      val event = MotionEvent.obtain(
        now, now, MotionEvent.ACTION_SCROLL, 1, arrayOf(MotionEvent.PointerProperties().apply { id = 0 }),
        arrayOf(MotionEvent.PointerCoords().apply { setAxisValue(MotionEvent.AXIS_SCROLL, amount) }),
        0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_ROTARY_ENCODER, 0,
      )
      try {
        compose.activity.dispatchGenericMotionEvent(event)
      } finally {
        event.recycle()
      }
    }
    compose.mainClock.advanceTimeBy(32)
  }

  @Test fun ditoEGhieraConAggiornamentoRotativo() = mixedInputs(true)
  @Test fun ditoEGhieraSenzaAggiornamentoRotativo() = mixedInputs(false)

  private fun mixedInputs(bezel: Boolean) {
    show(bezel = bezel)
    val window = compose.activity.window
    val before = FluidWearCapture.round(window)
    list.performTouchInput {
      down(Offset(center.x, height * 0.22f))
      moveTo(Offset(center.x, height * 0.78f), 120)
    }
    detent()
    assertEquals(0, calls)
    list.performTouchInput { up() }
    compose.mainClock.advanceTimeBy(3000)
    assertEquals("Il tiro completato dal dito deve contare una volta", 1, calls)
    assertEquals(listOf(FluidHapticEvent.Threshold), events)
    compose.runOnIdle { refreshing = false }
    compose.waitForIdle()
    val after = FluidWearCapture.round(window)
    for (x in before.width / 4 until 3 * before.width / 4) {
      assertEquals("L’arco deve sparire", before.getPixel(x, 4), after.getPixel(x, 4))
    }
  }

  @Test fun unEventoAppenaSottoLoScattoNonAggiorna() {
    watch()
    detent(0.9f)
    compose.mainClock.advanceTimeBy(500)
    assertEquals(0, calls)
    assertTrue(events.isEmpty())
  }

  @Test fun dueMezziScattiNonAggiornano() {
    watch()
    repeat(2) { detent(0.5f) }
    compose.mainClock.advanceTimeBy(500)
    assertEquals(0, calls)
    assertTrue(events.isEmpty())
  }

  @Test fun watch7SoloScorrimentoNonMostraLArcoNeAvviaLAggiornamento() {
    show(bezel = false)
    compose.mainClock.autoAdvance = false
    val window = compose.activity.window
    val before = FluidWearCapture.round(window)
    repeat(10) {
      detent()
      val frame = FluidWearCapture.round(window)
      val d = frame.width
      for (y in 0 until d / 12) for (x in d / 4 until 3 * d / 4) {
        assertEquals("scatto ${it + 1}, pixel $x,$y", before.getPixel(x, y), frame.getPixel(x, y))
      }
    }
    compose.mainClock.advanceTimeBy(600)
    assertEquals(0, calls)
    assertTrue(events.isEmpty())
  }

  @Test fun watch7SenzaLowresServonoTreScatti() {
    watch()
    for (count in 1..3) {
      repeat(count) { detent() }
      compose.mainClock.advanceTimeBy(600)
      assertEquals("scatti $count", if (count < 3) 0 else 1, calls)
    }
    assertEquals(listOf(FluidHapticEvent.Threshold), events)
  }

  @Test fun watch7RisalendoInFrettaServeUnaPausaInCima() {
    watch(initialItem = 6)
    assertTrue(listState.canScrollBackward)
    compose.runOnUiThread { listState.dispatchRawDelta(-10000f) }
    compose.mainClock.advanceTimeBy(32)
    assertTrue("lista arrivata in cima", !listState.canScrollBackward)
    repeat(5) { detent() }
    compose.mainClock.advanceTimeBy(500)
    assertTrue(events.isEmpty())
    assertEquals(0, calls)
    repeat(3) { detent() }
    compose.mainClock.advanceTimeBy(400)
    assertEquals(1, calls)
  }

  @Test fun watch7ArcoGradualeEAlRilascioRientra() {
    watch()
    val window = compose.activity.window
    val before = FluidWearCapture.round(window)
    fun pixels(): Int {
      compose.waitForIdle()
      val current = FluidWearCapture.round(window)
      val d = current.width
      // Solo i pixel illuminati, il binario tenue resta fuori dalla misura.
      return (0 until d / 8).sumOf { y ->
        (d / 4 until 3 * d / 4).count { x ->
          val color = current.getPixel(x, y)
          color != before.getPixel(x, y) && android.graphics.Color.green(color) > 85
        }
      }
    }
    detent()
    compose.mainClock.advanceTimeBy(32)
    val start = pixels()
    compose.mainClock.advanceTimeBy(112)
    val peak = pixels()
    compose.mainClock.advanceTimeBy(128)
    val returning = pixels()
    compose.mainClock.advanceTimeBy(800)
    val rest = pixels()
    assertTrue("crescita: $start → $peak", start in 1 until peak)
    assertTrue("ritorno: $peak → $returning → $rest", returning in 1 until peak)
    assertEquals(0, rest)
    assertEquals(0, calls)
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
      "FluidWearList", String::class.java, Modifier::class.java, TransformingLazyColumnState::class.java,
      Function0::class.java, Boolean::class.javaPrimitiveType, Function1::class.java, Composer::class.java, int, int,
    )
    type.getMethod(
      "FluidWearList", String::class.java, Modifier::class.java, Function1::class.java,
      TransformingLazyColumnState::class.java, Function0::class.java, Boolean::class.javaPrimitiveType,
      Composer::class.java, int, int,
    )
  }
}

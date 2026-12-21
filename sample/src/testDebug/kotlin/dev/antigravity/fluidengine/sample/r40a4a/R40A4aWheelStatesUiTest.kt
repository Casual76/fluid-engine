package dev.antigravity.fluidengine.sample.r40a4a

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidDurationWheel
import dev.antigravity.fluidengine.ui.fluid.FluidDurationWheelState
import dev.antigravity.fluidengine.ui.fluid.FluidLabels
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidTimeWheel
import dev.antigravity.fluidengine.ui.fluid.FluidTimeWheelState
import dev.antigravity.fluidengine.ui.fluid.FluidWheelPicker
import dev.antigravity.fluidengine.ui.fluid.FluidWheelPickerState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberFluidDurationWheelState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidTimeWheelState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidWheelPickerState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.LocalTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R40-A4a · P-119 · Stati pubblici delle ruote fuori da `FluidDateTimeSheet`:
 * - `FluidTimeWheel` + `FluidTimeWheelState` + `rememberFluidTimeWheelState()` (24h, 12h AM/PM, passo minuti, ruota ferma,
 *   due conferme di fila);
 * - `FluidDurationWheel` + `FluidDurationWheelState` + `rememberFluidDurationWheelState()`;
 * - `FluidWheelPicker` + `FluidWheelPickerState` + `rememberFluidWheelPickerState()`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h800dp-xhdpi")
class R40A4aWheelStatesUiTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private fun show(content: @Composable () -> Unit) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }, systemBars = false) {
        CompositionLocalProvider(
          LocalFluidLabels provides FluidLabels(),
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 1f),
        ) {
          Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            content()
          }
        }
      }
    }
    compose.waitForIdle()
    compose.mainClock.autoAdvance = false
  }

  private fun frames(count: Int) {
    repeat(count) {
      compose.mainClock.advanceTimeByFrame()
      Snapshot.sendApplyNotifications()
    }
  }

  private fun fling(description: String, dy: Float = -220f, durationMs: Long = 90L) {
    compose.onNodeWithContentDescription(description).performTouchInput {
      swipe(center, center.copy(y = center.y + dy), durationMs)
    }
  }

  // --- FluidTimeWheel: 24h, lancio e conferma immediata, due conferme di fila ---

  @Test
  fun `P-119 FluidTimeWheel 24h lanciata e confermata subito con stop consegna l ora al centro e regge due conferme di fila`() {
    var time by mutableStateOf(LocalTime.of(8, 10))
    val delivered = mutableListOf<LocalTime>()
    lateinit var state: FluidTimeWheelState

    show {
      state = rememberFluidTimeWheelState()
      FluidTimeWheel(
        time = time,
        onTimeChange = { time = it; delivered += it },
        use24Hour = true,
        locale = Locale.ITALY,
        state = state,
      )
    }

    // Ruota ferma: stop() lascia tutto invariato e non chiama onTimeChange.
    assertFalse(state.turning)
    assertEquals(LocalTime.of(8, 10), state.time)
    assertEquals(LocalTime.of(8, 10), compose.runOnIdle { state.stop() })
    assertTrue("ruota ferma non deve emettere cambi", delivered.isEmpty())

    // Lancia i minuti: mentre gira, turning == true e time != 08:10.
    fling("Minuti", dy = -260f, durationMs = 80L)
    frames(15)
    assertTrue("la ruota deve stare ancora girando", state.turning)
    val seenMidFling = state.time!!
    assertNotEquals("l'ora al centro si e' mossa prima della posa", LocalTime.of(8, 10), seenMidFling)
    assertEquals("onTimeChange non ancora chiamato prima di stop()", emptyList<LocalTime>(), delivered)

    // Prima conferma immediata: stop() ferma la ruota e consegna subito l'ora al centro.
    val firstConfirm = compose.runOnIdle { state.stop() }
    assertEquals(seenMidFling, firstConfirm)
    assertFalse("dopo stop() non gira piu'", state.turning)
    assertEquals(seenMidFling, time)
    assertEquals(listOf(seenMidFling), delivered)

    // Seconda conferma di fila (anche prima di altri fotogrammi e poi dopo assestamento): stessa ora, nessun doppio invio.
    val secondConfirmImmediate = compose.runOnIdle { state.stop() }
    assertEquals(seenMidFling, secondConfirmImmediate)
    assertEquals(listOf(seenMidFling), delivered)

    frames(200)
    val secondConfirmAfter = compose.runOnIdle { state.stop() }
    assertEquals(seenMidFling, secondConfirmAfter)
    assertEquals("nessun valore tardivo dopo lo stop()", listOf(seenMidFling), delivered)
    assertEquals(seenMidFling, time)
  }

  // --- FluidTimeWheel: 12h attraversando 11 -> 12 (AM -> PM) ---

  @Test
  fun `P-119 FluidTimeWheel 12h lanciata oltre le 12 consegna il periodo AM PM giusto con stop`() {
    var time by mutableStateOf(LocalTime.of(10, 30)) // 10:30 AM
    val delivered = mutableListOf<LocalTime>()
    lateinit var state: FluidTimeWheelState

    show {
      state = rememberFluidTimeWheelState()
      FluidTimeWheel(
        time = time,
        onTimeChange = { time = it; delivered += it },
        use24Hour = false,
        locale = Locale.US,
        state = state,
      )
    }

    // Lancia le ore in avanti oltre mezzogiorno (10 AM -> 12/1/2/... PM).
    fling("Ora", dy = -260f, durationMs = 80L)
    var mid = state.time!!
    var steps = 0
    while (state.turning && mid.hour < 12 && steps < 60) {
      frames(1)
      mid = state.time!!
      steps++
    }
    assertTrue("deve essere ancora in movimento oltre mezzogiorno (hour=${mid.hour})", state.turning && mid.hour >= 12)
    val stopped = compose.runOnIdle { state.stop() }
    assertEquals(mid, stopped)
    assertEquals(mid, time)
    assertEquals(listOf(mid), delivered)
    frames(180)
    assertEquals("dopo l'assestamento l'ora PM resta ferma li'", mid, time)
    assertEquals(listOf(mid), delivered)
  }

  // --- FluidTimeWheel: passo minuti (minuteInterval = 5 e 15) ---

  @Test
  fun `P-119 FluidTimeWheel con minuteInterval 5 e 15 ferma su un multiplo esatto del passo`() {
    var time by mutableStateOf(LocalTime.of(9, 0))
    val delivered = mutableListOf<LocalTime>()
    lateinit var state: FluidTimeWheelState

    show {
      state = rememberFluidTimeWheelState()
      FluidTimeWheel(
        time = time,
        onTimeChange = { time = it; delivered += it },
        use24Hour = true,
        locale = Locale.ITALY,
        minuteInterval = 15,
        state = state,
      )
    }

    fling("Minuti", dy = -200f, durationMs = 80L)
    frames(10)
    assertTrue(state.turning)
    val seen = state.time!!
    assertEquals("minuti sempre multipli di 15: $seen", 0, seen.minute % 15)
    val stopped = compose.runOnIdle { state.stop() }
    assertEquals(seen, stopped)
    assertEquals(0, stopped!!.minute % 15)
    assertEquals(seen, time)
    // Due conferme di fila
    assertEquals(seen, compose.runOnIdle { state.stop() })
    frames(180)
    assertEquals(seen, time)
  }

  // --- FluidDurationWheel + FluidDurationWheelState ---

  @Test
  fun `P-119 FluidDurationWheel espone stato pubblico con turning, seconds e stop immediato`() {
    var seconds by mutableLongStateOf(300L) // 5 min
    val delivered = mutableListOf<Long>()
    lateinit var state: FluidDurationWheelState

    show {
      state = rememberFluidDurationWheelState()
      FluidDurationWheel(
        seconds = seconds,
        onSecondsChange = { seconds = it; delivered += it },
        showSeconds = false,
        minuteInterval = 5,
        state = state,
      )
    }

    assertFalse(state.turning)
    assertEquals(300L, state.seconds)
    assertEquals(300L, compose.runOnIdle { state.stop() })
    assertTrue(delivered.isEmpty())

    fling("Minuti", dy = -240f, durationMs = 80L)
    frames(12)
    assertTrue(state.turning)
    val seen = state.seconds!!
    assertNotEquals(300L, seen)
    assertEquals("multiplo di 5 minuti", 0L, seen % 300L)

    val confirmed = compose.runOnIdle { state.stop() }
    assertEquals(seen, confirmed)
    assertFalse(state.turning)
    assertEquals(seen, seconds)
    assertEquals(listOf(seen), delivered)
    // Seconda conferma di fila
    assertEquals(seen, compose.runOnIdle { state.stop() })
    frames(180)
    assertEquals(listOf(seen), delivered)
  }

  // --- FluidWheelPicker + FluidWheelPickerState ---

  @Test
  fun `P-119 FluidWheelPicker espone stato pubblico coerente con turning, selectedIndex e stop`() {
    var selected by mutableIntStateOf(5)
    val delivered = mutableListOf<Int>()
    lateinit var state: FluidWheelPickerState

    show {
      state = rememberFluidWheelPickerState()
      FluidWheelPicker(
        count = 60,
        selected = selected,
        onSelectedChange = { selected = it; delivered += it },
        label = { it.toString() },
        cyclic = true,
        contentDescription = "Valore",
        state = state,
      )
    }

    assertFalse(state.turning)
    assertEquals(5, state.selectedIndex)
    assertEquals(listOf(5), compose.runOnIdle { state.stop() })
    assertTrue(delivered.isEmpty())

    fling("Valore", dy = -260f, durationMs = 80L)
    frames(14)
    assertTrue(state.turning)
    val seen = state.selectedIndex!!
    assertNotEquals(5, seen)

    val stopped = compose.runOnIdle { state.stop() }
    assertEquals(listOf(seen), stopped)
    assertFalse(state.turning)
    assertEquals(seen, selected)
    assertEquals(listOf(seen), delivered)
    // Seconda conferma di fila
    assertEquals(listOf(seen), compose.runOnIdle { state.stop() })
    frames(180)
    assertEquals(listOf(seen), delivered)
  }
}

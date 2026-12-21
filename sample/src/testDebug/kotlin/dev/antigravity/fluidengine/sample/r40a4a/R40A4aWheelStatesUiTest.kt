@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.r40a4a

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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

  // --- R40-A4a · Rilievo 3: chiamante che rifiuta/ignora il valore proposto da stop() ---

  @Test
  fun `P-119 se il chiamante rifiuta stop() su FluidTimeWheel lo stato torna al valore reale e non resta stantio`() {
    val initialTime = LocalTime.of(8, 10)
    val rejectedTimes = mutableListOf<LocalTime>()
    lateinit var timeState: FluidTimeWheelState
    show {
      timeState = rememberFluidTimeWheelState()
      FluidTimeWheel(
        time = initialTime,
        onTimeChange = { rejectedTimes += it }, // ignora/rifiuta: time resta 08:10
        use24Hour = true,
        locale = Locale.ITALY,
        state = timeState,
      )
    }
    fling("Minuti", dy = -260f, durationMs = 80L)
    frames(15)
    assertTrue(timeState.turning)
    val proposedTime = compose.runOnIdle { timeState.stop() }!!
    assertNotEquals("la proposta deve essere diversa dal valore iniziale", initialTime, proposedTime)
    assertEquals(listOf(proposedTime), rejectedTimes)
    frames(120)
    assertEquals("dopo il rifiuto timeState.time deve tornare al valore reale", initialTime, timeState.time)
    assertEquals("dopo il rifiuto il secondo stop() deve restituire il valore reale", initialTime, compose.runOnIdle { timeState.stop() })
  }

  @Test
  fun `P-119 se il chiamante rifiuta stop() su FluidDurationWheel lo stato torna al valore reale e non resta stantio`() {
    val initialDuration = 300L
    val rejectedDurations = mutableListOf<Long>()
    lateinit var durationState: FluidDurationWheelState
    show {
      durationState = rememberFluidDurationWheelState()
      FluidDurationWheel(
        seconds = initialDuration,
        onSecondsChange = { rejectedDurations += it }, // ignora/rifiuta: seconds resta 300L
        showSeconds = false,
        minuteInterval = 5,
        state = durationState,
      )
    }
    fling("Minuti", dy = -240f, durationMs = 80L)
    frames(12)
    assertTrue(durationState.turning)
    val proposedDuration = compose.runOnIdle { durationState.stop() }!!
    assertNotEquals(initialDuration, proposedDuration)
    assertEquals(listOf(proposedDuration), rejectedDurations)
    frames(120)
    assertEquals("dopo il rifiuto durationState.seconds deve tornare al valore reale", initialDuration, durationState.seconds)
    assertEquals("dopo il rifiuto il secondo stop() deve restituire il valore reale", initialDuration, compose.runOnIdle { durationState.stop() })
  }

  @Test
  fun `P-119 se il chiamante rifiuta stop() su FluidWheelPicker lo stato torna al valore reale e non resta stantio`() {
    val initialIndex = 5
    val rejectedIndices = mutableListOf<Int>()
    lateinit var pickerState: FluidWheelPickerState
    show {
      pickerState = rememberFluidWheelPickerState()
      FluidWheelPicker(
        count = 60,
        selected = initialIndex,
        onSelectedChange = { rejectedIndices += it }, // ignora/rifiuta: selected resta 5
        label = { it.toString() },
        cyclic = true,
        contentDescription = "Valore",
        state = pickerState,
      )
    }
    fling("Valore", dy = -260f, durationMs = 80L)
    frames(14)
    assertTrue(pickerState.turning)
    val proposedPicker = compose.runOnIdle { pickerState.stop() }
    assertNotEquals(listOf(initialIndex), proposedPicker)
    assertEquals(proposedPicker, rejectedIndices)
    frames(120)
    assertEquals("dopo il rifiuto pickerState.selectedIndex deve tornare al valore reale", initialIndex, pickerState.selectedIndex)
    assertEquals("dopo il rifiuto pickerState.indices deve tornare al valore reale", listOf(initialIndex), pickerState.indices)
    assertEquals("dopo il rifiuto il secondo stop() deve restituire il valore reale", listOf(initialIndex), compose.runOnIdle { pickerState.stop() })
  }

  // --- R40-A4a · Rilievo 4: fotogramma 0 pronto subito, 0 ricomposizioni extra, 0 scritture snapshot a riposo ---

  @Test
  fun `P-119 al fotogramma 0 di prima composizione time, seconds e selectedIndex sono gia' pronti con 0 ricomposizioni extra e 0 scritture a riposo`() {
    val t0 = LocalTime.of(9, 45)
    val d0 = 600L
    val p0 = 7

    var timeFrame0: LocalTime? = null
    var durationFrame0: Long? = null
    var pickerIndexFrame0: Int? = null
    var pickerListFrame0: List<Int>? = null
    var timeReads = 0
    var durationReads = 0
    var pickerReads = 0

    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }, systemBars = false) {
        CompositionLocalProvider(
          LocalFluidLabels provides FluidLabels(),
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 1f),
        ) {
          Column {
            val timeState = rememberFluidTimeWheelState()
            FluidTimeWheel(time = t0, onTimeChange = {}, use24Hour = true, locale = Locale.ITALY, state = timeState)
            val tNow = timeState.time
            if (timeReads == 0) timeFrame0 = tNow
            timeReads++
            Text("T=$tNow")

            val durationState = rememberFluidDurationWheelState()
            FluidDurationWheel(seconds = d0, onSecondsChange = {}, showSeconds = false, state = durationState)
            val dNow = durationState.seconds
            if (durationReads == 0) durationFrame0 = dNow
            durationReads++
            Text("D=$dNow")

            val pickerState = rememberFluidWheelPickerState()
            FluidWheelPicker(
              count = 20,
              selected = p0,
              onSelectedChange = {},
              label = { it.toString() },
              contentDescription = "P",
              state = pickerState,
            )
            val pNow = pickerState.selectedIndex
            val pList = pickerState.indices
            if (pickerReads == 0) {
              pickerIndexFrame0 = pNow
              pickerListFrame0 = pList
            }
            pickerReads++
            Text("P=$pNow")
          }
        }
      }
    }

    // Subito al fotogramma 0 (prima di avanzare altri fotogrammi): tutti e tre gia' valorizzati!
    assertEquals("FluidTimeWheelState.time pronto al fotogramma 0", t0, timeFrame0)
    assertEquals("FluidDurationWheelState.seconds pronto al fotogramma 0", d0, durationFrame0)
    assertEquals("FluidWheelPickerState.selectedIndex pronto al fotogramma 0", p0, pickerIndexFrame0)
    assertEquals("FluidWheelPickerState.indices pronto al fotogramma 0", listOf(p0), pickerListFrame0)

    // Avanza qualche fotogramma: 0 ricomposizioni extra!
    frames(5)
    assertEquals("0 ricomposizioni extra su FluidTimeWheelState", 1, timeReads)
    assertEquals("0 ricomposizioni extra su FluidDurationWheelState", 1, durationReads)
    assertEquals("0 ricomposizioni extra su FluidWheelPickerState", 1, pickerReads)

    // A riposo: 0 scritture snapshot su 15 fotogrammi.
    var writes = 0
    val handle = Snapshot.registerApplyObserver { changed, _ -> writes += changed.size }
    try {
      frames(15)
    } finally {
      handle.dispose()
    }
    assertEquals("0 scritture snapshot a riposo", 0, writes)
  }

  // --- R40-A4a · Revisione 2, rilievo 1: re-key nello stesso frame con lo stesso state ---

  @Test
  fun `P-119 re-key nello stesso fotogramma con lo stesso state su tutte e tre le ruote non scollega lo state`() {
    var gen by mutableIntStateOf(0)
    val t0 = LocalTime.of(11, 20)
    val d0 = 420L
    val p0 = 9
    lateinit var timeState: FluidTimeWheelState
    lateinit var durationState: FluidDurationWheelState
    lateinit var pickerState: FluidWheelPickerState

    show {
      timeState = rememberFluidTimeWheelState()
      durationState = rememberFluidDurationWheelState()
      pickerState = rememberFluidWheelPickerState()
      key(gen) {
        Column {
          FluidTimeWheel(time = t0, onTimeChange = {}, use24Hour = true, locale = Locale.ITALY, state = timeState)
          FluidDurationWheel(seconds = d0, onSecondsChange = {}, showSeconds = false, state = durationState)
          FluidWheelPicker(
            count = 30,
            selected = p0,
            onSelectedChange = {},
            label = { it.toString() },
            contentDescription = "R",
            state = pickerState,
          )
        }
      }
    }

    assertEquals(t0, timeState.time)
    assertEquals(d0, durationState.seconds)
    assertEquals(p0, pickerState.selectedIndex)

    compose.runOnIdle { gen = 1 }
    frames(4)

    assertEquals("FluidTimeWheelState.time deve restare collegato dopo re-key", t0, timeState.time)
    assertEquals("FluidTimeWheelState.stop() deve restare collegato dopo re-key", t0, compose.runOnIdle { timeState.stop() })
    assertEquals("FluidDurationWheelState.seconds deve restare collegato dopo re-key", d0, durationState.seconds)
    assertEquals("FluidDurationWheelState.stop() deve restare collegato dopo re-key", d0, compose.runOnIdle { durationState.stop() })
    assertEquals("FluidWheelPickerState.selectedIndex deve restare collegato dopo re-key", p0, pickerState.selectedIndex)
    assertEquals("FluidWheelPickerState.indices deve restare collegato dopo re-key", listOf(p0), pickerState.indices)
    assertEquals("FluidWheelPickerState.stop() deve restare collegato dopo re-key", listOf(p0), compose.runOnIdle { pickerState.stop() })
  }

  // --- R40-A4a · Revisione 2, rilievo 2: FluidDurationWheel sotto minimumSeconds con reducedMotion ---

  @Test
  fun `P-119 FluidDurationWheel sotto minimumSeconds con reducedMotion torna visivamente al minimo dopo stop()`() {
    var seconds by mutableLongStateOf(60L)
    lateinit var state: FluidDurationWheelState

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }, systemBars = false) {
        CompositionLocalProvider(
          LocalFluidLabels provides FluidLabels(),
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f),
        ) {
          Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            state = rememberFluidDurationWheelState()
            FluidDurationWheel(
              seconds = seconds,
              onSecondsChange = { seconds = it },
              showSeconds = false,
              state = state,
            )
          }
        }
      }
    }
    compose.waitForIdle()
    compose.mainClock.autoAdvance = false

    // Trascina la colonna Minuti da 1 giu' a 0 (sotto minimumSeconds = 60L) e tienila in giro fino a stop().
    compose.onNodeWithContentDescription("Minuti").performTouchInput {
      down(center)
      moveBy(Offset(0f, 30f), delayMillis = 16)
      moveBy(Offset(0f, 70f), delayMillis = 16)
      up()
    }
    frames(1)
    assertTrue("la ruota minuti deve stare ancora girando prima di stop()", state.turning)
    assertEquals("la colonna minuti e' su 0 prima di stop()", 0, state.hold.drivers[1].centred)

    val stopped = compose.runOnIdle { state.stop() }
    assertEquals("stop() restituisce il minimo 60L", 60L, stopped)
    frames(10)
    assertEquals("dopo il rientro la colonna minuti torna visivamente a 1 (non congelata su 0)", 1, state.hold.drivers[1].centred)
    assertEquals(60L, state.seconds)
    assertEquals(60L, seconds)
  }
}

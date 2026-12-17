@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.r39

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performTouchInput
import dev.antigravity.fluidengine.ui.fluid.FluidTimeWheelColumns
import dev.antigravity.fluidengine.ui.fluid.FluidTimeWheelState
import dev.antigravity.fluidengine.ui.fluid.FluidWheelDriver
import java.time.LocalTime
import java.util.Locale
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** R39-AC · La ruota di AM e PM guardata da dentro: a ogni fotogramma la voce nella fascia e' la parte del giorno che si consegna. */
class R39AcPeriodWheelTest : R39AcSheetFixture() {
  private val state = FluidTimeWheelState()
  private var time by mutableStateOf(LocalTime.of(11, 30))
  private var accept: (LocalTime) -> Boolean = { true }

  private fun open(from: LocalTime, locale: Locale = Locale.US, reduced: Boolean = false) {
    time = from
    page(reduced = reduced) {
      Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        FluidTimeWheelColumns(time, { if (accept(it)) time = it }, Modifier, use24Hour = false, locale = locale, minuteInterval = 1,
          hourDescription = "Ora", minuteDescription = "Minuti", enabled = true, state = state)
      }
    }
    compose.mainClock.autoAdvance = false
  }

  private val first get() = state.hold.drivers.size == 3 && state.hold.drivers[0].count == 2
  private val period: FluidWheelDriver get() = state.hold.drivers[if (first) 0 else 2]
  private val hours: FluidWheelDriver get() = state.hold.drivers[if (first) 1 else 0]

  /** [count] fotogrammi: in ognuno la fascia dice la parte del giorno che si consegnerebbe, e la ruota non salta. */
  private fun watch(count: Int) {
    var drum = period.position
    var hour = hours.position
    frames(count) {
      val told = state.showing(time)
      assertEquals("fotogramma $it, ore ${hours.position}, AM/PM ${period.position}", told.hour / 12, period.centred)
      assertEquals(told.hour % 12, hours.centred)
      val step = abs(hours.position - hour)
      if (step < 0.5f && hours.turning) assertTrue("AM e PM non saltano: $drum -> ${period.position} con le ore di $step", abs(period.position - drum) <= step + 0.01f)
      drum = period.position
      hour = hours.position
    }
  }

  private fun fling(sign: Int, rows: Int, locale: Locale = Locale.US, from: LocalTime = LocalTime.of(11, 30), reduced: Boolean = false) {
    open(from, locale, reduced)
    repeat(3) {
      fling("Ora", rows * sign)
      watch(300)
      assertTrue("ferma", !hours.turning && !period.moving)
      assertEquals("posata su una voce", (time.hour / 12).toFloat(), period.position, 0f)
    }
    settle()
  }

  @Test fun lanciAvanti() = fling(1, 2)
  @Test fun lanciIndietro() = fling(-1, 2)
  @Test fun lancioCorto() = fling(1, 1, from = LocalTime.of(22, 30))
  @Test fun inCoreanoVienePrima() = fling(1, 2, Locale.KOREA)
  @Test fun inItaliano() = fling(-1, 2, Locale.ITALY, LocalTime.of(0, 30))
  @Test fun animazioniSpente() = fling(1, 1, reduced = true)

  /** Col dito piano: a meta' strada fra 11 e 12 le due ruote cambiano voce insieme. */
  @Test fun colDitoPiano() {
    open(LocalTime.of(10, 30))
    wheel("Ora").performTouchInput { down(center); moveBy(Offset(0f, -20f), 16) }
    repeat(60) { wheel("Ora").performTouchInput { moveBy(Offset(0f, -3f), 16) }; watch(1) }
    repeat(60) { wheel("Ora").performTouchInput { moveBy(Offset(0f, 3f), 16) }; watch(1) }
    wheel("Ora").performTouchInput { advanceEventTime(200); up() }
    watch(60)
    assertEquals(LocalTime.of(10, 30), time)
    settle()
  }

  /** L'app non vuole il pomeriggio: alla posa tornano indietro tutt'e due. */
  @Test fun seLAppRifiutaTornaAncheAmEPm() {
    accept = { it.hour < 12 }
    open(LocalTime.of(11, 30))
    insieme("Ora" to 1)
    frames(3)
    assertEquals("intanto si vedeva PM", 1, period.centred)
    frames(120)
    assertEquals(LocalTime.of(11, 30), time)
    assertEquals(listOf(11, 0), listOf(hours.centred, period.centred))
    settle()
    assertEquals(0f, period.position, 0f)
  }

  /** Fermata fra 11 e 12 («Conferma»): la ruota di AM e PM finisce il suo passo. */
  @Test fun fermataAMetaStrada() {
    open(LocalTime.of(11, 30))
    wheel("Ora").performTouchInput { down(center); moveBy(Offset(0f, -20f), 16); moveBy(Offset(0f, -24f), 16) }
    frames(1)
    assertTrue("in mezzo: ${period.position}", period.position > 0.2f && period.position < 0.499f)
    val shown = compose.runOnIdle { state.stop(time) }
    assertEquals(LocalTime.of(11, 30), shown)
    frames(60)
    assertEquals(0f, period.position, 0f)
    wheel("Ora").performTouchInput { up() }
    settle()
    assertEquals(LocalTime.of(11, 30), time)
  }

  /** Un'ora cambiata dall'app mentre il dito tiene la ruota oltre le 12: si conta da quella nuova. */
  @Test fun lAppCambiaLOraIntanto() {
    open(LocalTime.of(11, 30))
    wheel("Ora").performTouchInput { down(center); moveBy(Offset(0f, -20f), 16); repeat(4) { moveBy(Offset(0f, -16f), 16) } }
    frames(2)
    assertEquals(LocalTime.of(12, 30), state.showing(time))
    compose.runOnUiThread { time = LocalTime.of(23, 10) }
    frames(2)
    assertEquals(LocalTime.of(0, 10), state.showing(time))
    watch(2)
    wheel("Ora").performTouchInput { advanceEventTime(200); up() }
    watch(60)
    assertEquals(LocalTime.of(0, 10), time)
    settle()
  }

  // -------- TalkBack mentre le ore girano --------

  @Test fun talkBackAumentaLeOreOltreLeDodici() {
    open(LocalTime.of(10, 30))
    fling("Ora")
    frames(20)
    val seen = state.showing(time)
    compose.runOnUiThread {
      wheel("Ora").fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == "Aumenta" }.action()
    }
    frames(120)
    assertEquals(seen.plusHours(1), time)
    assertEquals(time.hour / 12, period.centred)
    settle()
  }

  /** «Imposta» di TalkBack con la ruota oltre le 12: la strada corta parte dall'ora al centro, non da quella di prima del gesto. */
  @Test fun talkBackImpostaUnOraOltreLeDodici() {
    open(LocalTime.of(10, 30))
    wheel("Ora").performTouchInput { down(center); moveBy(Offset(0f, -20f), 16); repeat(12) { moveBy(Offset(0f, -16f), 16) } }
    frames(2)
    assertEquals(LocalTime.of(13, 30), state.showing(time))
    compose.runOnUiThread { wheel("Ora").fetchSemanticsNode().config[SemanticsActions.SetProgress].action!!.invoke(6f) }
    frames(2)
    assertEquals(LocalTime.of(18, 30), time)
    wheel("Ora").performTouchInput { advanceEventTime(200); up() }
    frames(120)
    assertEquals(LocalTime.of(18, 30), time)
    assertEquals(listOf(6, 1), listOf(hours.centred, period.centred))
    settle()
  }

  @Test fun talkBackGiraAmEPmMentreLeOreGirano() {
    open(LocalTime.of(10, 30))
    fling("Ora")
    frames(20)
    val before = period.centred
    val action = if (before == 0) "Aumenta" else "Diminuisci"
    compose.runOnUiThread {
      wheel("AM/PM").fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == action }.action()
    }
    assertEquals("subito", 1 - before, period.centred)
    watch(300)
    settle()
    assertEquals(time.hour / 12, period.centred)
  }

  @Test fun aRiposoNessunaScrittura() {
    open(LocalTime.of(11, 30))
    fling("Ora")
    frames(400)
    settle()
    var writes = 0
    val observer = androidx.compose.runtime.snapshots.Snapshot.registerGlobalWriteObserver { writes++ }
    compose.mainClock.advanceTimeBy(3_000)
    observer.dispose()
    assertEquals(0, writes)
  }
}

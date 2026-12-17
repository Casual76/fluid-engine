package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.BroadcastFrameClock
import java.time.LocalTime
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** R39-AC · I conti di AM e PM mentre la ruota delle ore gira. */
class R39AcNoonPureTest {
  /** Da ogni ora, fino a tre giri nei due versi, a passi di un centesimo di voce. */
  @Test fun `la ruota di AM e PM sta sulla parte del giorno dell'ora al centro, e non salta`() {
    for (from in 0..23) {
      var last = Float.NaN
      for (step in -3600..3600) {
        val position = from % 12 + step / 100f
        val row = fluidDetentRound(position)
        val hour = fluidTimeWheelHour12(from, fluidDetentWrap(row.toInt(), 12), row.toInt() - from % 12)
        assertEquals("contando le voci", Math.floorMod(from + row.toInt() - from % 12, 24), hour)
        val period = fluidTimeWheelPeriodRow(hour, position - row)
        assertEquals("da $from a $position: $period", (hour / 12).toFloat(), fluidDetentRound(period), 0f)
        assertTrue("fra le due voci", period in 0f..1f)
        if (position == row) assertEquals("su un'ora intera e' posata", (hour / 12).toFloat(), period, 0f)
        if (!last.isNaN()) assertTrue("da $from a $position: $last -> $period", abs(period - last) <= 0.0121f)
        last = period
      }
    }
  }

  /** L'ultima proposta ([FluidWheelLatest]): un'ora tenuta viva finche' il chiamante non risponde, e non un fotogramma di piu'. */
  @OptIn(ExperimentalCoroutinesApi::class)
  @Test fun `l'ultima proposta vale due fotogrammi, e una nuova non la cancella l'attesa di prima`() {
    val clock = BroadcastFrameClock()
    val dispatcher = StandardTestDispatcher()
    fun frame() { dispatcher.scheduler.runCurrent(); clock.sendFrame(0L); dispatcher.scheduler.runCurrent() }
    val latest = FluidWheelLatest("8:30", CoroutineScope(dispatcher + clock + Job()))
    latest.propose("9:30")
    frame()
    latest.propose("9:45")
    frame()
    assertEquals("la prima attesa e' finita, la seconda proposta no", "9:45", latest.value)
    frame()
    assertEquals("nessuna risposta: torna il valore dell'app", "8:30", latest.value)
    latest.propose("10:00")
    latest.composed("10:05")
    assertEquals("l'app ne ha messo un altro", "10:05", latest.value)
    frame(); frame()
    assertEquals("10:05", latest.value)
    latest.propose("11:00")
    latest.composed("10:05")
    assertEquals("ricomposta per altro, la risposta non c'e' ancora", "11:00", latest.value)
  }

  @Test fun `l'ora di 24 e' la stessa con e senza i minuti`() {
    for (from in 0..23) for (index in 0..11) for (rows in -30..30) {
      assertEquals(fluidTimeWheelHour12(LocalTime.of(from, 45), index, rows), LocalTime.of(fluidTimeWheelHour12(from, index, rows), 45))
    }
  }
}

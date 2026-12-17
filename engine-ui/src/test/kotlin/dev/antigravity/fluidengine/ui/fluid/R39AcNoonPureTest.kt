package dev.antigravity.fluidengine.ui.fluid

import java.time.LocalTime
import kotlin.math.abs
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

  @Test fun `l'ora di 24 e' la stessa con e senza i minuti`() {
    for (from in 0..23) for (index in 0..11) for (rows in -30..30) {
      assertEquals(fluidTimeWheelHour12(LocalTime.of(from, 45), index, rows), LocalTime.of(fluidTimeWheelHour12(from, index, rows), 45))
    }
  }
}

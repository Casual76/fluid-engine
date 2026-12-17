package dev.antigravity.fluidengine.sample.r39

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import dev.antigravity.fluidengine.foundation.FluidRecurrenceFrequency
import dev.antigravity.fluidengine.foundation.FluidRecurrenceRule
import dev.antigravity.fluidengine.ui.fluid.FluidCalendar
import dev.antigravity.fluidengine.ui.fluid.FluidCalendarState
import dev.antigravity.fluidengine.ui.fluid.FluidDateSelection
import dev.antigravity.fluidengine.ui.fluid.FluidDurationWheel
import dev.antigravity.fluidengine.ui.fluid.FluidRecurrenceSheet
import dev.antigravity.fluidengine.ui.fluid.FluidTimeWheel
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39-AC · Due ruote che si fermano nello stesso fotogramma. Ognuna propone il valore intero (l'ora, la durata) con la parte sua
 * cambiata: la seconda partiva dal valore dell'ultima composizione, e riportava la prima a com'era.
 */
class R39AcTwoWheelsTest : R39AcSheetFixture() {
  private fun centred(content: @androidx.compose.runtime.Composable () -> Unit) {
    page { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() } }
    compose.mainClock.autoAdvance = false
  }

  // -------- l'ora --------

  @Test fun nelFoglioOraEMinuti() {
    show()
    wheel("Minuti").performScrollTo()
    compose.mainClock.autoAdvance = false
    insieme("Ora" to 3, "Minuti" to 4)
    frames(120)
    assertEquals("15:04", written())
    settle()
    assertEquals(listOf("15", "04"), listOf(value("Ora"), value("Minuti")))
    tapConfirm()
    settle()
    assertEquals(LocalTime.of(15, 4), delivered())
  }

  /** Prima l'ora, poi i minuti dopo [n] fotogrammi: per nessuna distanza una delle due va persa. */
  @Test fun nelFoglioUnaDopoLAltra() {
    show()
    wheel("Minuti").performScrollTo()
    compose.mainClock.autoAdvance = false
    val lost = mutableListOf<String>()
    for (n in 0..70) {
      val before = written()
      wheel("Ora").performTouchInput { swipe(center, center.copy(y = center.y - 160f), 120) }
      frames(n)
      wheel("Minuti").performTouchInput { swipe(center, center.copy(y = center.y - 110f), 120) }
      frames(260)
      val after = written()
      if (after.take(2) == before.take(2) || after.drop(3) == before.drop(3)) lost += "$n: $before -> $after"
    }
    assertEquals(emptyList<String>(), lost)
  }

  /** Un giorno toccato nell'istante in cui la ruota si posa, prima del disegno dopo, non riporta l'ora indietro. */
  @Test fun ilGiornoToccatoAllaPosa() {
    show()
    wheel("Minuti").performScrollTo()
    compose.mainClock.autoAdvance = false
    fling("Minuti")
    val days = listOf(16, 17, 18, 20)
    fun day(i: Int) = compose.onAllNodes(hasContentDescription("${days[i % 4]} novembre 2026", substring = true) and hasClickAction(),
      useUnmergedTree = true).onFirst().fetchSemanticsNode().config
    repeat(300) { i ->
      frames(1)
      compose.runOnUiThread { day(i)[SemanticsActions.OnClick].action!!.invoke() }
    }
    settle()
    assertTrue(written(), written() != "12:00")
    assertEquals(written().drop(3), value("Minuti"))
  }

  /** Il giorno e un passo della ruota nello stesso fotogramma, in un ordine o nell'altro: restano tutt'e due. */
  @Test fun ilGiornoEUnPassoInsieme() {
    show()
    wheel("Minuti").performScrollTo()
    fun day(d: Int) = compose.onAllNodes(hasContentDescription("$d novembre 2026", substring = true) and hasClickAction(),
      useUnmergedTree = true).onFirst().fetchSemanticsNode().config
    val step = wheel("Minuti").fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == "Aumenta" }
    val first = day(17)
    val second = day(18)
    compose.runOnUiThread { first[SemanticsActions.OnClick].action!!.invoke(); step.action() }
    compose.waitForIdle()
    assertEquals("12:01" to true, written() to day(17).getOrNull(SemanticsProperties.Selected))
    compose.runOnUiThread { step.action(); second[SemanticsActions.OnClick].action!!.invoke() }
    compose.waitForIdle()
    assertEquals("12:02" to true, written() to day(18).getOrNull(SemanticsProperties.Selected))
  }

  @Test fun laRuotaDaSola() {
    var time by mutableStateOf(LocalTime.of(8, 30))
    centred { FluidTimeWheel(time, { time = it }, use24Hour = true, locale = Locale.ITALY) }
    insieme("Ora" to -2, "Minuti" to 5)
    frames(120)
    assertEquals(LocalTime.of(6, 35), time)
    settle()
    assertEquals(listOf("06", "35"), listOf(value("Ora"), value("Minuti")))
  }

  @Test fun oraEAmPmInsieme() {
    var time by mutableStateOf(LocalTime.of(8, 30))
    centred { FluidTimeWheel(time, { time = it }, use24Hour = false, locale = Locale.US) }
    insieme("Ora" to 2, "AM/PM" to 1)
    frames(120)
    assertEquals("10:30 PM", LocalTime.of(22, 30), time)
    insieme("Minuti" to 2, "AM/PM" to -1)
    frames(120)
    assertEquals(LocalTime.of(10, 32), time)
    insieme("Ora" to 1, "Minuti" to 1, "AM/PM" to 1)
    frames(120)
    assertEquals("tutte e tre", LocalTime.of(23, 33), time)
    settle()
  }

  /** L'app che rifiuta un'ora la vede sparire: il gesto dopo, su un'altra ruota, riparte dall'ora vera. */
  @Test fun unOraRifiutataNonTorna() {
    var time by mutableStateOf(LocalTime.of(8, 30))
    val asked = mutableListOf<LocalTime>()
    centred { FluidTimeWheel(time, { asked += it; if (it.hour == 8) time = it }, use24Hour = true, locale = Locale.ITALY) }
    insieme("Ora" to 3)
    frames(120)
    assertEquals(listOf(LocalTime.of(11, 30)), asked)
    insieme("Minuti" to 2)
    frames(120)
    assertEquals(listOf(LocalTime.of(11, 30), LocalTime.of(8, 32)), asked)
    assertEquals(LocalTime.of(8, 32), time)
    settle()
    assertEquals(listOf("08", "32"), listOf(value("Ora"), value("Minuti")))
  }

  // -------- la durata --------

  private fun duration(from: Long, minimum: Long = 1L, showSeconds: Boolean = true, vararg drags: Pair<String, Int>): Long {
    var seconds by mutableStateOf(from)
    centred { FluidDurationWheel(seconds, { seconds = it }, showSeconds = showSeconds, minimumSeconds = minimum) }
    insieme(*drags)
    frames(120)
    val told = seconds
    settle()
    assertEquals("e non cambia dopo", told, seconds)
    return told
  }

  @Test fun oreEMinutiDellaDurata() =
    assertEquals(3 * 3600L + 20 * 60L + 7, duration(3600L + 25 * 60L + 7, drags = arrayOf("Ore" to 2, "Minuti" to -5)))

  @Test fun minutiESecondiDellaDurata() =
    assertEquals(3600L + 28 * 60L + 2, duration(3600L + 25 * 60L + 7, drags = arrayOf("Minuti" to 3, "Secondi" to -5)))

  @Test fun tutteETreLeRuoteDellaDurata() =
    assertEquals(2 * 3600L + 26 * 60L + 8, duration(3600L + 25 * 60L + 7, drags = arrayOf("Ore" to 1, "Minuti" to 1, "Secondi" to 1)))

  /** Zero minuti da soli non si puo', ma con due ore accanto si': nessuna delle due ruote torna indietro. */
  @Test fun ilMinimoNonSiRiprendeIMinuti() =
    assertEquals(2 * 3600L, duration(60L, minimum = 60L, showSeconds = false, drags = arrayOf("Ore" to 2, "Minuti" to -1)))

  @Test fun ilMinimoNonSiRiprendeLeOre() =
    assertEquals(5 * 60L, duration(3600L, minimum = 60L, showSeconds = false, drags = arrayOf("Ore" to -1, "Minuti" to 5)))

  // -------- gli altri gruppi di ruote affiancate --------

  @Test fun meseEAnno() {
    val state = FluidCalendarState(YearMonth.of(2026, 11))
    page {
      var day by remember { mutableStateOf<FluidDateSelection>(FluidDateSelection.Single(LocalDate.of(2026, 11, 9))) }
      FluidCalendar(day, { day = it }, state = state, locale = Locale.ITALY, today = LocalDate.of(2026, 11, 9))
    }
    compose.onNodeWithText("novembre 2026").performClick()
    compose.waitForIdle()
    compose.mainClock.autoAdvance = false
    insieme("Mese" to 3, "Anno" to 2)
    frames(120)
    assertEquals(YearMonth.of(2028, 2), state.month)
    settle()
    assertEquals(listOf("febbraio", "2028"), listOf(value("Mese"), value("Anno")))
  }

  @Test fun ogniNEFrequenza() {
    val rules = mutableListOf<FluidRecurrenceRule?>()
    page {
      FluidRecurrenceSheet(true, {}, { rules += it }, start = LocalDate.of(2026, 11, 9),
        initialRule = FluidRecurrenceRule(FluidRecurrenceFrequency.Weekly, interval = 3), locale = Locale.ITALY)
    }
    wheel("Ogni").performScrollTo()
    compose.mainClock.autoAdvance = false
    insieme("Ogni" to 4, "Frequenza" to 1)
    frames(120)
    settle()
    assertEquals(listOf("7", "mesi"), listOf(value("Ogni"), value("Frequenza")))
    compose.onNode(hasText("Fine") and hasClickAction()).performClick()
    assertEquals(FluidRecurrenceFrequency.Monthly to 7, rules.single()!!.let { it.frequency to it.interval })
  }
}

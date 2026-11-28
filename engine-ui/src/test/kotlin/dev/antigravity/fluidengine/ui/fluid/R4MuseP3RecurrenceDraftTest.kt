package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.saveable.SaverScope
import dev.antigravity.fluidengine.foundation.FluidRecurrenceDay
import dev.antigravity.fluidengine.foundation.FluidRecurrenceEnd
import dev.antigravity.fluidengine.foundation.FluidRecurrenceFrequency
import dev.antigravity.fluidengine.foundation.FluidRecurrenceRule
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R4 · Muse W3 4 (scelta A di Alessio): nel pannello «Ripeti» ogni controllo cambia solo la sua parte della regola. Le
 * parti che il pannello non sa mostrare (posizioni, giorni del mese, mesi, il primo giorno della settimana) restano quelle
 * di partenza finché non si tocca il controllo che le sostituisce.
 */
class R4MuseP3RecurrenceDraftTest {
  /** Martedì 24 novembre 2026: il quarto martedì, e anche l'ultimo, del mese. */
  private val start = LocalDate.of(2026, 11, 24)
  private val workdays = listOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)

  /** «L'ultimo giorno lavorativo del mese», come arriva da Outlook: il pannello non sa mostrarla. */
  private val lastWorkday = FluidRecurrenceRule(
    FluidRecurrenceFrequency.Monthly,
    daysOfWeek = workdays.map { FluidRecurrenceDay(it) },
    setPositions = listOf(-1),
  )

  private fun draft(initial: FluidRecurrenceRule?) = FluidRecurrenceDraft(initial, start, Locale.ITALY)

  @Test fun `cambiare solo la fine tiene giorni e posizioni`() {
    val draft = draft(lastWorkday)
    draft.endMode = FluidEndMode.OnDate
    draft.endDate = LocalDate.of(2026, 12, 31)
    assertEquals(lastWorkday.copy(end = FluidRecurrenceEnd.OnDate(LocalDate.of(2026, 12, 31))), draft.rule())
  }

  @Test fun `cambiare solo ogni quanti mesi tiene giorni e posizioni`() {
    val draft = draft(lastWorkday)
    draft.interval = 2
    assertEquals(lastWorkday.copy(interval = 2), draft.rule())
  }

  @Test fun `un giorno in più della settimana tiene i mesi della regola`() {
    val summer = FluidRecurrenceRule(
      FluidRecurrenceFrequency.Weekly,
      daysOfWeek = listOf(FluidRecurrenceDay(DayOfWeek.MONDAY), FluidRecurrenceDay(DayOfWeek.WEDNESDAY)),
      monthsOfYear = listOf(Month.JUNE, Month.JULY, Month.AUGUST),
    )
    val draft = draft(summer)
    draft.weekdays = draft.weekdays + DayOfWeek.FRIDAY
    assertEquals(summer.copy(daysOfWeek = summer.daysOfWeek + FluidRecurrenceDay(DayOfWeek.FRIDAY)), draft.rule())
  }

  @Test fun `il primo giorno della settimana della regola resta`() {
    val sundays = lastWorkday.copy(weekStart = DayOfWeek.SUNDAY)
    val draft = draft(sundays)
    draft.endMode = FluidEndMode.AfterCount
    assertEquals(DayOfWeek.SUNDAY, draft.rule()?.weekStart)
  }

  @Test fun `la scelta toccata resta dopo una ricreazione`() {
    val draft = draft(lastWorkday)
    draft.endMode = FluidEndMode.AfterCount
    draft.count = 6
    val saver = fluidRecurrenceDraftSaver(lastWorkday, start, Locale.ITALY)
    val saved = with(saver) { AnyScope.save(draft) }!!
    val back = saver.restore(saved)!!
    assertEquals(lastWorkday.copy(end = FluidRecurrenceEnd.AfterCount(6)), back.rule())
  }

  @Test fun `toccare la riga accesa del giorno del mese la sceglie davvero`() {
    val fifteenth = FluidRecurrenceRule(FluidRecurrenceFrequency.Monthly, daysOfMonth = listOf(15))
    // Per «il 15» il pannello accende la riga «il 24» (il giorno dell'inizio): toccarla vuol dire sceglierla. Prima il
    // tocco non cambiava i campi, e la regola restava «il 15».
    val sameRow = draft(fifteenth).apply { monthly = FluidMonthlyMode.DayOfMonth }
    assertEquals(FluidRecurrenceRule(FluidRecurrenceFrequency.Monthly), sameRow.rule())
  }

  // --- Le guardie: il controllo toccato sostituisce davvero la sua parte (verdi anche prima) ------------------------

  @Test fun `toccare un altro giorno del mese sostituisce giorni e posizioni`() {
    val ordinal = draft(lastWorkday).apply { monthly = FluidMonthlyMode.OrdinalWeekday }
    assertEquals(
      FluidRecurrenceRule(FluidRecurrenceFrequency.Monthly, daysOfWeek = listOf(FluidRecurrenceDay(DayOfWeek.TUESDAY, 4))),
      ordinal.rule(),
    )
  }

  @Test fun `una scelta pronta sostituisce la regola e tornare a Personalizza non la rimette`() {
    val draft = draft(lastWorkday)
    draft.preset = FluidRecurrencePreset.Weekly
    assertEquals(FluidRecurrenceRule(FluidRecurrenceFrequency.Weekly), draft.rule())
    // Come fa il pannello toccando «Personalizza» dopo «Ogni settimana».
    draft.frequency = FluidRecurrenceFrequency.Weekly
    draft.interval = 1
    draft.preset = FluidRecurrencePreset.Custom
    val rule = draft.rule()!!
    assertEquals(FluidRecurrenceFrequency.Weekly, rule.frequency)
    assertTrue("niente posizioni della regola di prima: ${rule.setPositions}", rule.setPositions.isEmpty())
  }

  @Test fun `Mai resta mai e una regola nuova nasce dal pannello`() {
    assertNull(draft(lastWorkday).apply { preset = FluidRecurrencePreset.Never }.rule())
    assertNull(draft(null).rule())
    assertEquals(FluidRecurrenceRule(FluidRecurrenceFrequency.Monthly), draft(null).apply { preset = FluidRecurrencePreset.Monthly }.rule())
    assertEquals(lastWorkday, draft(lastWorkday).rule())
  }

  private object AnyScope : SaverScope {
    override fun canBeSaved(value: Any): Boolean = true
  }
}

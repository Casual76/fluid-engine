package dev.antigravity.fluidengine.sample.r39

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.FluidRecurrenceDay
import dev.antigravity.fluidengine.foundation.FluidRecurrenceEnd
import dev.antigravity.fluidengine.foundation.FluidRecurrenceFrequency
import dev.antigravity.fluidengine.foundation.FluidRecurrenceRule
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidCalendar
import dev.antigravity.fluidengine.ui.fluid.FluidCalendarState
import dev.antigravity.fluidengine.ui.fluid.FluidDateSelection
import dev.antigravity.fluidengine.ui.fluid.FluidDurationCapsule
import dev.antigravity.fluidengine.ui.fluid.FluidRecurrenceSheet
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEngine
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * R39-AC · «Ripeti»: «Fine» mentre gira «Ogni N» consegna il numero al centro della ruota. Prima consegnava quello di prima
 * del gesto, e una ripetizione si salvava col numero sbagliato senza un avviso.
 */
class R39AcRecurrenceTest : R39AcSheetFixture() {
  private val rules = mutableListOf<FluidRecurrenceRule?>()
  private val start = LocalDate.of(2026, 11, 9)
  private val everyThreeWeeks = FluidRecurrenceRule(FluidRecurrenceFrequency.Weekly, interval = 3)

  private fun repeatSheet(
    rule: FluidRecurrenceRule = everyThreeWeeks, font: Float = 1f, mode: ThemeMode = ThemeMode.LIGHT, reduced: Boolean = false,
  ) {
    page(font, mode, reduced) {
      // L'app non chiude il foglio: cosi' si vede dove si e' fermata la ruota.
      FluidRecurrenceSheet(true, {}, { rules += it }, start = start, initialRule = rule, locale = Locale.ITALY)
    }
  }

  private fun done() = compose.onNode(hasText("Fine") and hasClickAction())
  private fun tapDone() = done().performTouchInput { down(center); advanceEventTime(60); up() }
  private fun rule(): FluidRecurrenceRule = checkNotNull(rules.single())

  /** Lancia [names], aspetta [ms], «Fine». La ruota resta dov'era al tocco, e quella e' la regola consegnata. */
  private fun lancia(ms: Long, vararg names: String) {
    names.forEach { wheel(it).performScrollTo() }
    compose.waitForIdle()
    compose.mainClock.autoAdvance = false
    names.forEach { fling(it) }
    compose.mainClock.advanceTimeBy(ms)
    tapDone()
    compose.mainClock.advanceTimeBy(32)
    assertEquals("una conferma, subito", 1, rules.size)
    val delivered = rule()
    settle()
    compose.mainClock.advanceTimeBy(4_000)
    println("R39-AC ripeti $ms ms ${names.toList()}: consegnata ${delivered.interval} ${delivered.frequency}, ruota ${value("Ogni")} ${value("Frequenza")}")
    if ("Ogni" in names) assertNotEquals("la ruota era gia' partita", 3, delivered.interval)
    if ("Frequenza" in names) assertNotEquals("la ruota era gia' partita", FluidRecurrenceFrequency.Weekly, delivered.frequency)
    assertEquals("la ruota resta sul numero consegnato", value("Ogni"), delivered.interval.toString())
    val words = listOf("giorni", "settimane", "mesi", "anni")
    assertEquals("e sulla frequenza consegnata", value("Frequenza"), words[delivered.frequency.ordinal])
    assertEquals(1, rules.size)
  }

  @Test fun dopo100ms() { repeatSheet(); lancia(100, "Ogni") }
  @Test fun dopo300ms() { repeatSheet(); lancia(300, "Ogni") }
  @Test fun dopo1000ms() { repeatSheet(); lancia(1000, "Ogni") }
  @Test fun laFrequenza() { repeatSheet(); lancia(48, "Frequenza") }
  @Test fun tuttEDue() { repeatSheet(); lancia(48, "Ogni", "Frequenza") }
  @Test fun animazioniSpente() { repeatSheet(reduced = true); lancia(48, "Ogni") }
  @Test fun temaScuro() { repeatSheet(mode = ThemeMode.DARK); lancia(300, "Ogni") }
  @Test fun testoDoppio() { repeatSheet(font = 2f); lancia(300, "Ogni") }
  @Test @Config(qualifiers = "it-rIT-w800dp-h360dp-land-xhdpi") fun telefonoOrizzontale() { repeatSheet(); lancia(300, "Ogni") }
  @Test @Config(qualifiers = "it-rIT-w1280dp-h800dp-land-xhdpi") fun tablet() { repeatSheet(); lancia(300, "Ogni") }
  @Test @Config(qualifiers = "it-rIT-w400dp-h480dp-xhdpi") fun schermoDiviso() { repeatSheet(); lancia(300, "Ogni") }

  /** Col dito fermo sulla ruota si sa che cosa c'e' al centro: 200 px in su, 16 di presa, voci da 64. */
  private fun treVociCol(finger: () -> Unit = {}) {
    repeatSheet()
    wheel("Ogni").performScrollTo()
    compose.mainClock.autoAdvance = false
    wheel("Ogni").performTouchInput { down(center); repeat(20) { moveBy(Offset(0f, -10f), 16) } }
    compose.mainClock.advanceTimeBy(32)
    finger()
  }

  @Test fun colDitoAncoraSullaRuotaEDaTalkBack() {
    treVociCol()
    compose.runOnUiThread { done().fetchSemanticsNode().config[SemanticsActions.OnClick].action!!.invoke() }
    assertEquals("ogni 6", 6, rule().interval)
    wheel("Ogni").performTouchInput { up() }
    settle()
    assertEquals("6", value("Ogni"))
  }

  /** Il dito che scende su «Fine» ferma la ruota; se lascia il tasto senza premere non si conferma niente. */
  @Test fun ilDitoCheScendeFermaLaRuota() {
    repeatSheet()
    wheel("Ogni").performScrollTo()
    compose.mainClock.autoAdvance = false
    fling("Ogni")
    compose.mainClock.advanceTimeBy(300)
    done().performTouchInput { down(center) }
    compose.mainClock.advanceTimeBy(600)
    val stopped = value("Ogni")
    assertNotEquals("3", stopped)
    compose.mainClock.advanceTimeBy(3_000)
    assertEquals("ferma", stopped, value("Ogni"))
    done().performTouchInput { cancel() }
    settle()
    assertEquals(0, rules.size)
    done().performClick()
    assertEquals(stopped, rule().interval.toString())
  }

  /** R4: di una regola ricca cambia solo il numero girato, anche in corsa. */
  @Test fun ilRestoDellaRegolaRestaComEra() {
    val rich = FluidRecurrenceRule(
      FluidRecurrenceFrequency.Monthly, interval = 2, end = FluidRecurrenceEnd.AfterCount(7),
      daysOfWeek = listOf(FluidRecurrenceDay(DayOfWeek.MONDAY), FluidRecurrenceDay(DayOfWeek.TUESDAY)), setPositions = listOf(1, 3),
    )
    repeatSheet(rich)
    wheel("Ogni").performScrollTo()
    compose.mainClock.autoAdvance = false
    fling("Ogni")
    compose.mainClock.advanceTimeBy(300)
    tapDone()
    compose.mainClock.advanceTimeBy(32)
    assertNotEquals(2, rule().interval)
    assertEquals(rich, rule().copy(interval = 2))
    settle()
  }

  @Test fun annullaNonConsegnaNiente() {
    repeatSheet()
    wheel("Ogni").performScrollTo()
    compose.mainClock.autoAdvance = false
    fling("Ogni")
    compose.mainClock.advanceTimeBy(300)
    compose.onNodeWithText("Annulla").performClick()
    settle()
    assertEquals(0, rules.size)
  }

  // -------- tastiera fisica --------

  private fun conLaTastiera(font: Float = 1f) {
    repeatSheet(font = font)
    keyboard()
    tabTo("Ogni")
    val band = wheel("Ogni").fetchSemanticsNode()
    val middle = band.positionInRoot.y + band.size.height / 2f
    val reach = 17f * minOf(font, 1.6f) * 2f
    assertTrue("la fascia e' in vista", band.boundsInRoot.top <= middle - reach && band.boundsInRoot.bottom >= middle + reach)
    repeat(3) { key(Key.DirectionDown) }
    key(Key.DirectionUp)
    assertEquals("5", value("Ogni"))
    key(Key.DirectionRight)
    assertEquals("Frequenza", focused())
    key(Key.DirectionDown)
    assertEquals("mesi", value("Frequenza"))
    tabTo("Fine")
    key(Key.Enter)
    assertEquals(5, rule().interval)
    assertEquals(FluidRecurrenceFrequency.Monthly, rule().frequency)
  }

  @Test fun tastiera() = conLaTastiera()
  @Test fun tastieraTestoDoppio() = conLaTastiera(2f)
  @Test @Config(qualifiers = "it-rIT-w800dp-h360dp-land-xhdpi") fun tastieraOrizzontale() = conLaTastiera()
  @Test @Config(qualifiers = "it-rIT-w400dp-h480dp-xhdpi") fun tastieraSchermoDiviso() = conLaTastiera()
  @Test @Config(qualifiers = "it-rIT-w1280dp-h800dp-land-xhdpi") fun tastieraTablet() = conLaTastiera()
}

/** R39-AC · Le ruote che si chiudono mentre girano: quello che si vedeva al centro resta scelto. */
class R39AcClosedWhileTurningTest : R39AcSheetFixture() {
  private var seconds by mutableStateOf(45 * 60L)

  private fun capsule(reduced: Boolean = false) {
    page(reduced = reduced) {
      Box(Modifier.fillMaxSize().padding(40.dp), contentAlignment = Alignment.TopCenter) {
        FluidDurationCapsule(seconds, { seconds = it })
      }
    }
    compose.onNodeWithText("45 min").performClick()
    compose.waitForIdle()
  }

  private fun chiudi(close: () -> Unit, vararg names: String) {
    compose.mainClock.autoAdvance = false
    names.forEach { fling(it) }
    compose.mainClock.advanceTimeBy(200)
    close()
    compose.mainClock.advanceTimeBy(64)
    val kept = seconds
    settle()
    compose.mainClock.advanceTimeBy(4_000)
    println("R39-AC durata ${names.toList()}: $kept, poi $seconds")
    assertNotEquals("la durata girata si tiene", 45 * 60L, kept)
    if ("Ore" in names) assertTrue("anche le ore: $kept", kept >= 3600)
    if ("Minuti" in names) assertNotEquals("anche i minuti: $kept", 45L, kept / 60 % 60)
    assertEquals("e non cambia dopo", kept, seconds)
    assertTrue("il popover e' chiuso", compose.onAllNodesWithContentDescription("Minuti").fetchSemanticsNodes().isEmpty())
  }

  private fun fuori() { compose.onRoot().performTouchInput { click(Offset(width / 2f, height - 20f)) } }
  private fun indietro() { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() } }

  @Test fun durataToccandoFuori() { capsule(); chiudi(::fuori, "Minuti") }
  @Test fun durataConIndietro() { capsule(); chiudi(::indietro, "Minuti") }
  @Test fun durataOreEMinuti() { capsule(); chiudi(::fuori, "Ore", "Minuti") }
  @Test fun durataAnimazioniSpente() { capsule(reduced = true); chiudi(::indietro, "Ore") }

  /**
   * La durata chiusa a ruota lanciata: la ruota si ferma li'. Il popover resta ancora un quarto di secondo mentre esce, e se la
   * ruota corresse il telefono continuerebbe a vibrare a ogni voce di una durata gia' tenuta.
   */
  @Test fun chiusaLaDurataLaRuotaNonVibraPiu() {
    val played = mutableListOf<FluidHapticEvent>()
    val haptics = object : FluidHaptics {
      override val engine = FluidHapticEngine.Off
      override fun play(event: FluidHapticEvent) { played += event }
    }
    fun ticks() = played.count { it == FluidHapticEvent.Tick || it == FluidHapticEvent.DragTick }
    seconds = 5 * 60L
    page(haptics = haptics) {
      Box(Modifier.fillMaxSize().padding(40.dp), contentAlignment = Alignment.TopCenter) { FluidDurationCapsule(seconds, { seconds = it }) }
    }
    compose.onNodeWithText("5 min").performClick()
    compose.waitForIdle()
    compose.mainClock.autoAdvance = false
    fling("Minuti")
    frames(10)
    assertTrue("mentre gira vibra a ogni voce: $played", ticks() >= 2)
    indietro()
    played.clear()
    frames(8)
    assertTrue("il popover sta ancora uscendo", compose.onAllNodesWithContentDescription("Minuti", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    frames(60)
    assertEquals("chiusa, niente tic: $played", 0, ticks())
    settle()
  }

  /** Coi limiti del calendario il mese al centro si porta dentro, anche chiudendo le ruote che girano. */
  private fun limite(min: LocalDate?, max: LocalDate?, rows: Int, wanted: YearMonth) {
    val state = FluidCalendarState(YearMonth.of(2026, 11))
    page {
      var day by remember { mutableStateOf<FluidDateSelection>(FluidDateSelection.Single(LocalDate.of(2026, 11, 9))) }
      FluidCalendar(day, { day = it }, state = state, locale = Locale.ITALY, today = LocalDate.of(2026, 11, 9), minDate = min, maxDate = max)
    }
    compose.onNodeWithText("novembre 2026").performClick()
    compose.waitForIdle()
    compose.mainClock.autoAdvance = false
    // L'anno sotto il dito, una voce piu' in la': quel mese di quell'anno e' fuori dai limiti.
    wheel("Anno").performTouchInput { down(center); moveBy(Offset(0f, -20f * rows), 16); repeat(8) { moveBy(Offset(0f, -8f * rows), 16) } }
    frames(2)
    compose.runOnUiThread {
      compose.onNode(hasText("novembre 2026") and hasClickAction()).fetchSemanticsNode().config[SemanticsActions.OnClick].action!!.invoke()
    }
    frames(2)
    assertEquals(wanted, state.month)
    assertEquals(false, state.isMonthYearPickerShown)
    settle()
    assertEquals(wanted, state.month)
  }

  @Test fun calendarioColMassimo() = limite(null, LocalDate.of(2027, 2, 10), 1, YearMonth.of(2027, 2))
  @Test fun calendarioColMinimo() = limite(LocalDate.of(2025, 12, 20), null, -1, YearMonth.of(2025, 12))

  private fun calendario(name: String) {
    val state = FluidCalendarState(YearMonth.of(2026, 11))
    page {
      var day by remember { mutableStateOf<FluidDateSelection>(FluidDateSelection.Single(LocalDate.of(2026, 11, 9))) }
      FluidCalendar(day, { day = it }, state = state, locale = Locale.ITALY, today = LocalDate.of(2026, 11, 9))
    }
    compose.onNodeWithText("novembre 2026").performClick()
    compose.waitForIdle()
    compose.mainClock.autoAdvance = false
    fling(name)
    compose.mainClock.advanceTimeBy(200)
    compose.onNode(hasText("novembre 2026") and hasClickAction()).performClick()
    compose.mainClock.advanceTimeBy(32)
    val shown = state.month
    println("R39-AC calendario $name: $shown")
    assertNotEquals("il mese girato resta", YearMonth.of(2026, 11), shown)
    assertEquals("chiuse", false, state.isMonthYearPickerShown)
    settle()
    compose.mainClock.advanceTimeBy(4_000)
    assertEquals("e non cambia dopo", shown, state.month)
  }

  @Test fun calendarioMese() = calendario("Mese")
  @Test fun calendarioAnno() = calendario("Anno")
}

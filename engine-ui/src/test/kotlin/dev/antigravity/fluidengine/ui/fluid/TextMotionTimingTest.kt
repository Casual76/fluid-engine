package dev.antigravity.fluidengine.ui.fluid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextMotionTimingTest {
  private val ms = 1_000_000L

  private fun RevealTracker.show(text: String, open: Boolean = false, first: Boolean = false) =
    update(
      text, FluidRevealMillis * ms, FluidRewriteMillis * ms, animateFirst = first,
      unit = FluidTextArrivalUnit.Character, staggerNanos = FluidTextMotion.CharStaggerMillis * ms,
      spreadNanos = FluidTextMotion.ArrivalSpreadMillis * ms, lagNanos = FluidTextMotion.ArrivalLagMillis * ms,
      open = open, exitNanos = FluidTextMotion.ExitMillis * ms,
    )

  @Test fun `una parola riscritta non lascia un vuoto mentre aspetta la fine`() {
    val tracker = RevealTracker()
    tracker.show("Già")
    tracker.show("È", open = true)
    tracker.stamp(0L)
    tracker.stamp(160 * ms)
    tracker.settle(160 * ms)
    assertEquals(RevealPending, tracker.revealing.single().born)
    assertTrue("il testo precedente deve restare leggibile", tracker.leaving)
    assertEquals(0f, tracker.leavingProgress(160 * ms), 0f)
    tracker.show("È ")
    tracker.stamp(168 * ms)
    assertTrue(tracker.revealing.single().born <= 168 * ms)
    tracker.stamp(600 * ms)
    assertTrue(tracker.settle(600 * ms))
  }

  @Test fun `una correzione in volo non fa apparire nitido il testo mai letto`() {
    for (hz in listOf(60, 120)) {
      val tracker = RevealTracker()
      tracker.show("Già")
      tracker.show("Blu")
      assertTrue(tracker.takeLeavingStart())
      tracker.stamp(0L)
      val frame = 1_000_000_000L / hz
      tracker.stamp(frame)
      tracker.show("È qui")
      assertFalse("a $hz Hz il layout di Blu non deve uscire pieno", tracker.takeLeavingStart())
      assertTrue("a $hz Hz Già deve ancora vedersi", tracker.leaving)
      tracker.stamp(2 * frame)
      assertTrue("la correzione non riparte da zero", tracker.revealing.first().born <= 2 * frame)
    }
  }

  @Test fun `la prima parola corretta durante il suo arrivo conserva i quattrocento millisecondi`() {
    val tracker = RevealTracker()
    tracker.show("Caffè", first = true)
    tracker.stamp(0L)
    tracker.stamp(100 * ms)
    val births = tracker.revealing.map { it.born }
    tracker.show("Felicità")
    assertFalse("nessuna copia piena della parola appena nata", tracker.leaving)
    assertEquals(births, tracker.revealing.take(births.size).map { it.born })
    assertTrue(tracker.revealing.all { it.durationNanos == FluidRevealMillis * ms })
    tracker.stamp(600 * ms)
    tracker.stamp(1_200 * ms)
    assertTrue(tracker.settle(1_200 * ms))
  }

  @Test fun `la coda lunga con accenti e testo RTL resta ordinata e si svuota`() {
    val text = "a\u0300 già אבג ".repeat(120)
    val tracker = RevealTracker()
    tracker.show(text, first = true)
    for (i in 0..40) {
      val now = i * 1_000_000_000L / 120
      tracker.stamp(now)
      if (i % 3 == 0) tracker.show(text, first = true)
    }
    val tokens = tracker.revealing
    assertEquals(840, tokens.size)
    assertEquals("a\u0300", text.substring(tokens.first().start, tokens.first().end))
    assertTrue(tokens.zipWithNext().all { (a, b) -> a.end <= b.start && a.born < b.born })
    assertTrue(tokens.last().born <= (FluidTextMotion.ArrivalLagMillis + FluidTextMotion.ArrivalSpreadMillis) * ms)
    assertTrue(tracker.settle(700 * ms))
    assertTrue(tracker.revealing.isEmpty())
  }

  @Test fun `la revisione del testo già letto non spegne la parola che sta arrivando`() {
    for ((revised, tail) in listOf("Ciaa mondo" to 0, "Ciaa mondo bello" to 5, "Ci mondo" to 0)) {
      val tracker = RevealTracker()
      tracker.show("Ciao")
      tracker.show("Ciao mondo")
      for (frame in 0..9) tracker.stamp(frame * 1_000_000_000L / 60)
      val shift = revised.indexOf("mondo") - 5
      val flying = tracker.revealing.associate { it.start + shift to it.born }
      assertTrue("«mondo» deve essere già in volo", flying.values.count { it != RevealPending } >= 2)
      tracker.show(revised)
      assertTrue("$revised: la lettera corretta esce sfocata", tracker.leaving)
      assertEquals(3.coerceAtMost(revised.indexOf(' ')), tracker.leavingFrom)
      assertEquals("$revised: esce solo il testo già letto", 5, tracker.leavingTo)
      for ((start, born) in flying) {
        assertEquals("$revised: «mondo» a $start conserva la nascita", born, tracker.revealing.single { it.start == start }.born)
      }
      assertEquals(tail, tracker.revealing.count { it.start >= revised.indexOf("mondo") + 5 })
      val now = 10 * 1_000_000_000L / 60
      tracker.stamp(now)
      val replaced = tracker.revealing.filter { it.start < revised.indexOf("mondo") }
      assertTrue("$revised: l'uscita parte con la sua sostituta", replaced.all { it.born >= 9 * 1_000_000_000L / 60 })
      assertEquals(0f, tracker.leavingProgress(replaced.minOfOrNull { it.born } ?: now), 0f)
      tracker.stamp(2_000 * ms)
      assertTrue(tracker.settle(2_000 * ms))
    }
  }

  /** Ricontrollo R1–R4: la virgola, la parola ripetuta, la coda dentro un'altra parola, la parola riscritta. */
  @Test fun `la revisione ritrova il tratto in arrivo al suo posto e non altrove`() {
    for (unit in listOf(FluidTextArrivalUnit.Character, FluidTextArrivalUnit.Word)) {
      for ((arriving, revised, kept) in listOf(
        Triple("Ciao mondo", "Ciao, mondo", 6),
        Triple("Ciao mondo", "Ciaa mondo mondo", 5),
        Triple("Ciao a", "Ciaa a casa", 5),
        Triple("Ciao mondo", "Ciaa monde", 5),
      )) {
        val tracker = RevealTracker()
        val show = { text: String ->
          tracker.update(
            text, FluidRevealMillis * ms, FluidRewriteMillis * ms, animateFirst = false, unit = unit,
            staggerNanos = FluidTextMotion.CharStaggerMillis * ms, spreadNanos = FluidTextMotion.ArrivalSpreadMillis * ms,
            lagNanos = FluidTextMotion.ArrivalLagMillis * ms, exitNanos = FluidTextMotion.ExitMillis * ms,
          )
        }
        show("Ciao")
        show(arriving)
        for (frame in 0..9) tracker.stamp(frame * 1_000_000_000L / 60)
        val first = tracker.revealing.first { it.start == 5 }
        assertTrue("$unit «$arriving»: la prima parola deve essere in volo", first.born != RevealPending)
        show(revised)
        val heir = tracker.revealing.first { it.start == kept }
        assertEquals("$unit «$revised»: il pezzo a $kept eredita il tempo", first.born, heir.born)
        val borrowed = tracker.revealing.filter { it.start > kept + arriving.length - 5 && it.born != RevealPending }
        assertTrue("$unit «$revised»: nessun pezzo nuovo nasce in prestito: $borrowed", borrowed.isEmpty())
      }
    }
  }
}

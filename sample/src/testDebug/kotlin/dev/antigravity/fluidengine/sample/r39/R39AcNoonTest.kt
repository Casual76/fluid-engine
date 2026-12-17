package dev.antigravity.fluidengine.sample.r39

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import dev.antigravity.fluidengine.ui.fluid.FluidDateTimeSheet
import java.text.DateFormatSymbols
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * R39-AC · A 12 ore mattina e pomeriggio sono quelli che si leggono, in ogni istante. Prima AM e PM giravano solo alla posa: chi
 * portava le 11:30 di mattina fino all'una e confermava un attimo prima consegnava l'1:30 di notte.
 */
class R39AcNoonTest : R39AcSheetFixture() {
  private var round by mutableIntStateOf(0)
  private var start = LocalTime.of(11, 30)
  private lateinit var words: Locale

  /** Un foglio a 12 ore nella lingua [locale]; [from] ne apre uno nuovo su un'altra ora. */
  private fun open(locale: Locale) {
    words = locale
    page {
      key(round) {
        FluidDateTimeSheet(true, {}, { results += it }, clock = clock, locale = locale, zone = rome, use24Hour = false,
          initialInstant = LocalDateTime.of(LocalDate.of(2026, 11, 10), start).atZone(rome).toInstant())
      }
    }
  }

  private fun from(time: LocalTime) {
    results.clear()
    start = time
    settle()
    compose.runOnUiThread { round++ }
    compose.waitForIdle()
    wheel("Ora").performScrollTo()
    compose.waitForIdle()
    assertEquals(time, read())
    compose.mainClock.autoAdvance = false
  }

  /** L'ora che si legge sopra le ruote, mattina o pomeriggio compresi. */
  private fun read(): LocalTime {
    val text = written()
    val (am, pm) = DateFormatSymbols.getInstance(words).amPmStrings
    assertEquals("una parte del giorno sola in «$text»", true, text.contains(am) != text.contains(pm))
    val (h, m) = Regex("(\\d+):(\\d+)").find(text)!!.destructured
    return LocalTime.of(h.toInt() % 12 + if (text.contains(pm)) 12 else 0, m.toInt())
  }

  /** Il dito prende la ruota delle ore: 20 px di presa, e da li' ogni voce sono 64. */
  private fun hold(sign: Int) = wheel("Ora").performTouchInput { down(center); moveBy(Offset(0f, -20f * sign), 16) }
  private fun drag(px: Float) = wheel("Ora").performTouchInput { moveBy(Offset(0f, -px), 16) }
  private fun drop() = wheel("Ora").performTouchInput { advanceEventTime(200); up() }

  // -------- tutte le ore, nei due versi --------

  /** Da ognuna delle 24 ore, di una voce: si legge l'ora vicina, la si conferma in corsa, ed e' quella. */
  private fun everyHour(locale: Locale) {
    open(locale)
    val wrong = mutableListOf<String>()
    for (hour in 0..23) for (sign in listOf(1, -1)) {
      from(LocalTime.of(hour, 30))
      hold(sign)
      repeat(8) { drag(8f * sign) }
      frames(2)
      val wanted = LocalTime.of(Math.floorMod(hour + sign, 24), 30)
      val seen = read()
      drop()
      tapConfirm()
      frames(2)
      val told = delivered()
      frames(90)
      val after = read()
      if (seen != wanted || told != wanted || after != wanted) wrong += "$hour $sign: in vista $seen, consegnata $told, dopo $after"
    }
    assertEquals(emptyList<String>(), wrong)
    settle()
  }

  @Test fun tutteLeOreInItaliano() = everyHour(Locale.ITALY)
  @Test fun tutteLeOreInInglese() = everyHour(Locale.US)
  @Test fun tutteLeOreInCoreano() = everyHour(Locale.KOREA)

  /** Un dito solo che fa due giri interi: a ogni voce l'ora e la parte del giorno sono quelle. */
  private fun around(locale: Locale, sign: Int) {
    open(locale)
    from(LocalTime.of(9, 15))
    hold(sign)
    for (row in 1..48) {
      repeat(4) { drag(16f * sign) }
      frames(1)
      assertEquals("voce $row", LocalTime.of(Math.floorMod(9 + row * sign, 24), 15), read())
    }
    drop()
    frames(120)
    assertEquals("due giri interi", LocalTime.of(9, 15), read())
    settle()
  }

  @Test fun dueGiriAvantiInItaliano() = around(Locale.ITALY, 1)
  @Test fun dueGiriIndietroInItaliano() = around(Locale.ITALY, -1)
  @Test fun dueGiriAvantiInInglese() = around(Locale.US, 1)
  @Test fun dueGiriIndietroInInglese() = around(Locale.US, -1)

  // -------- vicino a mezzogiorno e a mezzanotte --------

  /** Passo di 4 px da un'ora prima a un'ora dopo: si legge l'ora di prima, poi quella dopo, e mai altro in mezzo. */
  private fun slowly(locale: Locale, hour: Int, sign: Int) {
    open(locale)
    from(LocalTime.of(hour, 0))
    hold(sign)
    val seen = mutableListOf(read())
    repeat(32) { drag(4f * sign); frames(1); read().let { if (it != seen.last()) seen += it } }
    assertEquals((0..2).map { LocalTime.of(Math.floorMod(hour + it * sign, 24), 0) }, seen)
    drop()
    tapConfirm()
    frames(2)
    assertEquals(seen.last(), delivered())
    settle()
  }

  @Test fun mezzogiornoAvanti() = slowly(Locale.US, 11, 1)
  @Test fun mezzogiornoIndietro() = slowly(Locale.US, 12, -1)
  @Test fun mezzanotteAvanti() = slowly(Locale.US, 23, 1)
  @Test fun mezzanotteIndietro() = slowly(Locale.US, 0, -1)
  @Test fun mezzogiornoAvantiInItaliano() = slowly(Locale.ITALY, 11, 1)
  @Test fun mezzogiornoIndietroInItaliano() = slowly(Locale.ITALY, 12, -1)
  @Test fun mezzanotteAvantiInItaliano() = slowly(Locale.ITALY, 23, 1)
  @Test fun mezzanotteIndietroInItaliano() = slowly(Locale.ITALY, 0, -1)

  /** Un lancio lungo, confermato dopo [after] fotogrammi: quello che si legge al tocco, quello che arriva, quello che resta. */
  private fun flung(after: Int) {
    open(Locale.ITALY)
    from(LocalTime.of(11, 30))
    fling("Ora", 2)
    frames(after)
    tapConfirm()
    val told = delivered()
    frames(1)
    assertEquals("si legge quello che si e' consegnato", told, read())
    frames(240)
    assertEquals("e resta", told, read())
    settle()
  }

  @Test fun lancioDopo6() = flung(6)
  @Test fun lancioDopo20() = flung(20)
  @Test fun lancioDopo60() = flung(60)
  @Test fun lancioDopo120() = flung(120)

  /** Lasciato correre: la posa non cambia quello che si leggeva un fotogramma prima, se la voce e' la stessa. */
  @Test fun laPosaNonCambiaLaParteDelGiorno() {
    open(Locale.ITALY)
    from(LocalTime.of(11, 30))
    fling("Ora", 2)
    var last = read()
    var jumps = 0
    frames(400) {
      val now = read()
      if (now.hour % 12 == last.hour % 12 && now != last) jumps++
      last = now
    }
    assertNotEquals(LocalTime.of(11, 30), last)
    assertEquals("mai la stessa ora con la parte del giorno cambiata", 0, jumps)
    settle()
    assertEquals(last, read())
  }

  // -------- le due ruote insieme --------

  /** AM e PM girati dal dito mentre le ore passano le 12: vale la parte del giorno che la persona ha messo. */
  @Test fun laParteDelGiornoScelteDalDitoVince() {
    open(Locale.US)
    from(LocalTime.of(11, 30))
    // Le ore restano sotto il dito sull'una: si legge 1:30 PM.
    wheel("Ora").performTouchInput { down(0, center); updatePointerBy(0, Offset(0f, -20f)); move(16); repeat(8) { updatePointerBy(0, Offset(0f, -16f)); move(16) } }
    frames(2)
    assertEquals(LocalTime.of(13, 30), read())
    val period = wheel("AM/PM").fetchSemanticsNode().let { it.positionInRoot + Offset(it.size.width / 2f, it.size.height / 2f) } -
      wheel("Ora").fetchSemanticsNode().positionInRoot
    wheel("Ora").performTouchInput {
      down(1, period); updatePointerBy(1, Offset(0f, 20f)); move(16); repeat(8) { updatePointerBy(1, Offset(0f, 8f)); move(16) }
    }
    frames(2)
    assertEquals("col dito su AM", LocalTime.of(1, 30), read())
    wheel("Ora").performTouchInput { advanceEventTime(200); up(1) }
    frames(60)
    assertEquals("posata su AM, con le ore ancora sotto l'altro dito", LocalTime.of(1, 30), read())
    wheel("Ora").performTouchInput { advanceEventTime(200); up(0) }
    frames(60)
    assertEquals(LocalTime.of(1, 30), read())
    tapConfirm()
    settle()
    assertEquals(LocalTime.of(1, 30), delivered())
    assertEquals("AM", value("AM/PM"))
  }

  @Test @Config(qualifiers = "it-rIT-w800dp-h360dp-land-xhdpi") fun orizzontale() = slowly(Locale.ITALY, 11, 1)
}

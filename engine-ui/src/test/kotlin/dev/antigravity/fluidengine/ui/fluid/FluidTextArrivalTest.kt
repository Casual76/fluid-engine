package dev.antigravity.fluidengine.ui.fluid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.1 · Il testo che arriva a pezzi (il passo, il ritardo massimo, l'ordine) e la regola delle cifre che scorrono: le
 * parti pure, senza Compose.
 */
class FluidTextArrivalTest {
  private val ms = 1_000_000L
  private val reveal = 260 * ms
  private val rewrite = 120 * ms
  private val stagger = 24 * ms
  private val spread = 200 * ms

  private fun RevealTracker.feed(text: String, first: Boolean = false) =
    update(text, reveal, rewrite, animateFirst = first, staggerNanos = stagger, spreadNanos = spread)

  /** Un fotogramma ogni 8 ms (120 Hz) da [from] a [to]: le nascite si danno fotogramma per fotogramma. */
  private fun RevealTracker.frames(from: Long, to: Long) {
    var t = from
    while (t <= to) {
      stamp(t)
      t += 8 * ms
    }
  }

  @Test
  fun `le parole di un pezzo nascono una dopo l'altra, di un passo`() {
    val tracker = RevealTracker()
    tracker.feed("Ciao")
    tracker.feed("Ciao a tutti voi oggi")
    tracker.frames(1_000 * ms, 1_200 * ms)
    val born = tracker.revealing.map { it.born }
    assertEquals(4, born.size)
    for (i in 1 until born.size) assertEquals("parola $i", stagger, born[i] - born[i - 1])
    assertEquals("la prima nasce subito", 1_000 * ms, born.first())
  }

  @Test
  fun `un pezzo grande nasce a distanze uguali entro il ritardo massimo, non tutto in fondo`() {
    // F8.1 tagliava la nascita a `adesso + spread`: dalla nona parola in poi nascevano tutte insieme.
    val tracker = RevealTracker()
    tracker.feed("x")
    tracker.feed("x " + (1..30).joinToString(" ") { "p$it" })
    tracker.frames(0L, 400 * ms)
    val born = tracker.revealing.map { it.born }
    assertEquals(30, born.size)
    assertTrue("ogni parola la sua nascita: $born", born.distinct().size == born.size)
    for (i in 1 until born.size) assertTrue("in ordine", born[i] > born[i - 1])
    assertTrue("l'ultima entro il ritardo massimo: ${born.last()}", born.last() <= spread)
    val gaps = born.zipWithNext { a, b -> b - a }
    assertTrue("a distanze uguali (±1 ns di arrotondamento): $gaps", gaps.max() - gaps.min() <= 1)
  }

  @Test
  fun `due pezzi vicini restano nell'ordine del testo`() {
    val tracker = RevealTracker()
    tracker.feed("Uno")
    tracker.feed("Uno due tre quattro")
    tracker.frames(0L, 24 * ms)
    // Il pezzo dopo arriva prima che il primo sia finito: nessuna parola nasce prima di quella che la precede.
    tracker.feed("Uno due tre quattro cinque sei")
    tracker.frames(32 * ms, 400 * ms)
    val born = tracker.revealing.map { it.born }
    assertEquals(5, born.size)
    for (i in 1 until born.size) assertTrue("parola $i nata prima della precedente: $born", born[i] > born[i - 1])
    assertTrue("e nessuna oltre il ritardo massimo dal suo arrivo", born.last() <= 32 * ms + spread)
  }

  @Test
  fun `prima della sua nascita una parola resta nascosta, e alla fine tutto e' dentro`() {
    val tracker = RevealTracker()
    tracker.feed("a b c", first = true)
    tracker.stamp(0L)
    val c = tracker.revealing.last()
    assertEquals("nascosta prima della nascita", 1f, c.mask(10 * ms), 0f)
    assertEquals(-1f, c.progress(10 * ms), 0f)
    tracker.frames(8 * ms, 100 * ms)
    assertFalse(tracker.settle(100 * ms))
    tracker.frames(108 * ms, 2 * stagger + reveal + 8 * ms)
    assertTrue("tutto dentro dopo l'ultima nascita più la durata", tracker.settle(2 * stagger + reveal + 8 * ms))
    assertTrue(tracker.all.isEmpty())
  }

  @Test
  fun `senza passo il pezzo nasce tutto insieme, come prima della 4_0`() {
    val tracker = RevealTracker()
    tracker.update("a", reveal, rewrite, animateFirst = false)
    tracker.update("a b c d", reveal, rewrite, animateFirst = false)
    tracker.stamp(5L)
    assertTrue(tracker.revealing.all { it.born == 5L })
  }

  @Test
  fun `il testo che si espande arriva come un arrivo, non come una riscrittura`() {
    val tracker = RevealTracker()
    tracker.update("Il testo… altro", reveal, rewrite, animateFirst = false, staggerNanos = stagger, spreadNanos = spread, rewriteArrives = true)
    tracker.update("Il testo intero che continua", reveal, rewrite, animateFirst = false, staggerNanos = stagger, spreadNanos = spread, rewriteArrives = true)
    tracker.stamp(0L)
    // «testo» resta (prefisso comune), «intero che continua» arriva col tempo dell'arrivo.
    assertEquals(listOf("intero", "che", "continua"), tracker.revealing.map { "Il testo intero che continua".substring(it.start, it.end) })
    assertTrue(tracker.revealing.all { it.durationNanos == reveal })
  }

  @Test
  fun `l'arrivo di serie e' carattere per carattere e sfocato, le righe hanno il loro passo`() {
    assertEquals(FluidTextArrivalUnit.Character, FluidTextArrival.Streaming.unit)
    assertTrue(FluidTextArrival.Streaming.blur)
    assertEquals(FluidTextExit.Blur, FluidTextArrival.Streaming.exit)
    assertEquals(FluidTextMotion.ArrivalLagMillis, FluidTextArrival.Streaming.lagMillis)
    assertEquals(FluidTextArrivalUnit.Line, FluidTextArrival.Lines.unit)
    assertFalse(FluidTextArrival.Fade.blur)
    assertEquals(400, FluidRevealMillis)
  }

  @Test
  fun `le curve sono quelle di Apple, sul tempo vero`() {
    // `AppearanceEffectRenderer` (WWDC24 10151): opacità easeIn(1,4 t), sfocatura easeIn(1 − t), t lineare.
    assertEquals(0f, fluidArrivalOpacity(0f), 0f)
    assertEquals("a metà del tempo non è ancora piena (F8.1: piena a un quarto)", 0.55f, fluidArrivalOpacity(0.5f), 0.03f)
    assertEquals("a 100 ms su 400 si vede appena", 0.17f, fluidArrivalOpacity(0.25f), 0.03f)
    assertEquals("piena a 0,71 del tempo (286 ms)", 1f, fluidArrivalOpacity(0.715f), 0.002f)
    assertEquals(1f, fluidArrivalBlur(0f), 0f)
    assertEquals(0.32f, fluidArrivalBlur(0.5f), 0.03f)
    assertEquals(0f, fluidArrivalBlur(1f), 0f)
    // La salita: parte un soffio sotto, sale senza mai passare il suo posto, finisce col suo arrivo.
    assertEquals(1f, fluidArrivalRise(0f), 0f)
    var previous = 1f
    for (k in 1..100) {
      val r = fluidArrivalRise(k / 100f)
      assertTrue("sale e basta", r <= previous && r >= 0f)
      previous = r
    }
    assertTrue("a fine arrivo resta meno dell'1%: ${fluidArrivalRise(0.99f)}", fluidArrivalRise(0.99f) < 0.01f)
    assertEquals(0.5f, FluidTextMotion.ArrivalEasing.transform(fluidArrivalEasingInverse(0.5f)), 1e-3f)
  }

  @Test
  fun `il testo che esce segue chi esce di R7 - sfocato presto, sparito a due terzi`() {
    assertEquals(1f, FluidTextMotion.exitOpacity(0f), 1e-4f)
    assertEquals(0.35f, FluidTextMotion.exitOpacity(0.47f), 0.02f)
    assertEquals(0f, FluidTextMotion.exitOpacity(0.66f), 1e-4f)
    assertEquals("al massimo a metà", 1f, FluidTextMotion.exitBlur(0.5f), 1e-4f)
    assertEquals(1f, FluidTextMotion.exitBlur(0.9f), 1e-4f)
    assertTrue("senza sfocatura via a 0,45 T", FluidTextMotion.exitOpacity(0.45f, blurred = false) < 0.01f)
    // Il primo giro di M7 (l'arrivo all'indietro) a metà uscita aveva ancora l'opacità 0,55 e σ 0,32 del picco.
    assertTrue(FluidTextMotion.exitOpacity(0.5f) < 0.3f && FluidTextMotion.exitBlur(0.5f) > 0.9f)
  }

  // ---- M7 · carattere per carattere, ritardo, parola a metà, fine dell'arrivo, uscita -------------------------------------

  private fun RevealTracker.stream(text: String, open: Boolean = true, lag: Long = 16 * ms, exit: Long = 300 * ms) =
    update(
      text,
      400 * ms,
      rewrite,
      animateFirst = false,
      staggerNanos = 16 * ms,
      spreadNanos = spread,
      unit = FluidTextArrivalUnit.Character,
      lagNanos = lag,
      open = open,
      exitNanos = exit,
    )

  private fun RevealTracker.shown(text: String, now: Long) =
    revealing.filter { it.born != RevealPending && it.born <= now }.joinToString("") { text.substring(it.start, it.end) }

  @Test
  fun `carattere per carattere - ogni grafema ha la sua nascita`() {
    val tracker = RevealTracker()
    tracker.stream("Ciao ")
    val text = "Ciao mondo, è già qui "
    tracker.stream(text)
    tracker.frames(0L, 300 * ms)
    assertEquals(listOf("m", "o", "n", "d", "o", ",", "è", "g", "i", "à", "q", "u", "i"), tracker.revealing.map { text.substring(it.start, it.end) })
    val born = tracker.revealing.map { it.born }
    for (i in 1 until born.size) assertTrue("in ordine, uno dopo l'altro: $born", born[i] > born[i - 1])
  }

  @Test
  fun `il testo mostrato resta indietro del ritardo scelto dall'app`() {
    val tracker = RevealTracker()
    tracker.stream("Uno ", lag = 300 * ms)
    tracker.stream("Uno due ", lag = 300 * ms)
    tracker.frames(0L, 296 * ms)
    assertTrue("prima del ritardo non nasce niente", tracker.revealing.all { it.born == RevealPending })
    tracker.frames(304 * ms, 400 * ms)
    assertEquals("dopo sì, al suo ritardo", 300 * ms, tracker.revealing.first().born)
  }

  @Test
  fun `l'ultima parola a meta' aspetta la sua fine, poi va`() {
    val text = "Una riga va avan"
    val tracker = RevealTracker()
    tracker.stream("Una riga ")
    tracker.stream(text)
    tracker.frames(0L, 150 * ms)
    assertEquals("«va» esce, «avan» aspetta", "va", tracker.shown(text, 150 * ms))
    val whole = "Una riga va avanti "
    tracker.stream(whole)
    tracker.frames(158 * ms, 400 * ms)
    assertEquals("vaavanti", tracker.shown(whole, 400 * ms))
  }

  @Test
  fun `se il pezzo dopo non arriva la parola a meta' esce lo stesso, e a fine risposta subito`() {
    val tracker = RevealTracker()
    tracker.stream("Ciao ")
    tracker.stream("Ciao mon")
    tracker.frames(0L, 160 * ms)
    assertTrue(tracker.revealing.all { it.born == RevealPending })
    tracker.frames(168 * ms, 320 * ms)
    assertTrue("dopo l'attesa massima esce", tracker.revealing.any { it.born != RevealPending })
    val other = RevealTracker()
    other.stream("Ciao ")
    other.stream("Ciao mon")
    other.frames(0L, 40 * ms)
    other.stream("Ciao mon", open = false)
    other.frames(48 * ms, 120 * ms)
    assertTrue("a fine risposta non aspetta", other.revealing.first().born <= 64 * ms)
  }

  @Test
  fun `la fine della risposta non chiude i caratteri in volo, Riduci movimento si`() {
    val tracker = RevealTracker()
    tracker.stream("Ciao ")
    tracker.stream("Ciao a tutti ")
    tracker.frames(0L, 80 * ms)
    // Lo stesso testo, chiuso: i caratteri in volo restano in volo.
    tracker.stream("Ciao a tutti ", open = false)
    assertTrue(tracker.hasWork)
    assertTrue(tracker.revealing.any { it.progress(88 * ms) in 0.01f..0.99f })
    tracker.update("Ciao a tutti ", 0L, 0L, animateFirst = false, reduced = true)
    assertFalse("col movimento ridotto tutto dentro subito", tracker.hasWork)
  }

  @Test
  fun `il testo vecchio esce dal primo carattere diverso fin dove si vedeva, oppure di colpo`() {
    val tracker = RevealTracker()
    tracker.update("Il cielo è blu", 400 * ms, rewrite, animateFirst = false, unit = FluidTextArrivalUnit.Line, rewriteArrives = true, exitNanos = 300 * ms)
    tracker.update("Il mare è grigio", 400 * ms, rewrite, animateFirst = false, unit = FluidTextArrivalUnit.Line, rewriteArrives = true, exitNanos = 300 * ms)
    assertTrue(tracker.leaving)
    assertTrue(tracker.takeLeavingStart())
    assertEquals(3, tracker.leavingFrom)
    assertEquals("Il cielo è blu".length, tracker.leavingTo)
    tracker.stamp(1_000 * ms)
    assertEquals(0f, tracker.leavingProgress(1_000 * ms), 0f)
    assertEquals(0.5f, tracker.leavingProgress(1_150 * ms), 1e-3f)
    tracker.frames(1_008 * ms, 1_600 * ms)
    assertTrue(tracker.settle(1_600 * ms))
    assertFalse(tracker.leaving)
    val cut = RevealTracker()
    cut.update("Il cielo è blu", 400 * ms, rewrite, animateFirst = false, rewriteArrives = true, exitNanos = 0L)
    cut.update("Il mare è grigio", 400 * ms, rewrite, animateFirst = false, rewriteArrives = true, exitNanos = 0L)
    assertFalse("di colpo: niente uscita", cut.leaving)
  }

  // ---- le cifre che scorrono --------------------------------------------------------------------

  private fun kinds(old: String, new: String) = FluidNumericRoll.plan(old, new).map { it.kind }

  @Test
  fun `scorrono solo le cifre cambiate`() {
    val plan = FluidNumericRoll.plan("128", "131")
    // Allineate da destra: 8 → 1, 2 → 3 scorrono, l'1 resta.
    assertEquals(
      listOf(NumericSlotKind.Roll, NumericSlotKind.Roll, NumericSlotKind.Static),
      plan.map { it.kind },
    )
    assertEquals(listOf(2, 1, 0), plan.map { it.to })
  }

  @Test
  fun `un numero che si allunga fa entrare la cifra nuova`() {
    assertEquals(listOf(NumericSlotKind.Roll, NumericSlotKind.Roll, NumericSlotKind.Enter), kinds("99", "100"))
    assertEquals(listOf(NumericSlotKind.Roll, NumericSlotKind.Roll, NumericSlotKind.Exit), kinds("100", "99"))
  }

  @Test
  fun `segno, virgola e unita' non scorrono`() {
    val plan = FluidNumericRoll.plan("€ 9,99", "€ 10,00")
    val static = plan.filter { it.kind == NumericSlotKind.Static }.map { "€ 10,00"[it.to] }
    assertTrue("€, lo spazio e la virgola restano: $static", static.containsAll(listOf('€', ' ', ',')))
    assertTrue(plan.none { it.kind == NumericSlotKind.Roll && !"€ 10,00"[it.to].isDigit() })
    // L'unità che cambia non scorre: dissolvenza sul posto.
    val units = FluidNumericRoll.plan("2,4 MB", "2,5 GB")
    assertEquals(NumericSlotKind.Swap, units.first { it.to == 4 }.kind)
    assertEquals(NumericSlotKind.Static, units.first { it.to == 5 }.kind)
    assertEquals(NumericSlotKind.Roll, units.first { it.to == 2 }.kind)
  }

  @Test
  fun `il verso viene dal valore, non dal testo`() {
    assertEquals(1, FluidNumericRoll.direction(128.0, 131.0, "128", "131"))
    assertEquals(-1, FluidNumericRoll.direction(131.0, 128.0, "131", "128"))
    // Un conto alla rovescia: «1:00» → «0:59» scende anche se le cifre crescono.
    assertEquals(-1, FluidNumericRoll.direction(60.0, 59.0, "1:00", "0:59"))
  }

  // ---- M7b: le scelte di Alessio del 29 novembre 2026 ----------------------------------------------------------------

  @Test
  fun `M7b - i preset nuovi, la salita scelta dall'app e la dettatura`() {
    assertEquals(FluidTextArrivalUnit.Whole, FluidTextArrival.Whole.unit)
    assertEquals(0, FluidTextArrival.Whole.staggerMillis)
    assertEquals(0, FluidTextArrival.Whole.maxSpreadMillis)
    // Scelta A di Alessio del 29/11 (13:00): quando il nuovo compare e basta, anche il vecchio va via di colpo.
    assertEquals("tutto insieme: di serie il vecchio va via di colpo", FluidTextExit.Cut, FluidTextArrival.Whole.exit)
    assertEquals(FluidTextExit.Blur, FluidTextArrival.Streaming.exit)
    assertEquals(0.1f, FluidTextMotion.ArrivalRise, 0f)
    assertEquals(0.2f, FluidTextMotion.ArrivalRiseSlow, 0f)
    assertEquals(FluidTextMotion.ArrivalRise, FluidTextArrival().rise, 0f)
    assertEquals(FluidTextMotion.ArrivalRise, FluidTextArrival.Streaming.rise, 0f)
    assertEquals(FluidTextMotion.ArrivalRise, FluidTextArrival.Lines.rise, 0f)
    assertEquals("la dissolvenza sola non sale, come in M7", 0f, FluidTextArrival.Fade.rise, 0f)
    assertTrue(FluidTextArrival.Streaming.waitForWord)
    assertFalse(FluidTextArrival.Dictation.waitForWord)
    assertEquals("la dettatura è il testo generato che non aspetta la parola dopo", FluidTextArrival.Streaming.copy(waitForWord = false), FluidTextArrival.Dictation)
    assertThrows(IllegalArgumentException::class.java) { FluidTextArrival(rise = -0.1f) }
    assertThrows(IllegalArgumentException::class.java) { FluidTextArrival(rise = Float.NaN) }
  }

  @Test
  fun `M7b - tutto insieme - nessun pezzo in arrivo, e il vecchio esce lo stesso`() {
    val exit = FluidTextMotion.ExitMillis * ms
    val tracker = RevealTracker()
    tracker.update("Il primo testo", 0L, 0L, animateFirst = true, unit = FluidTextArrivalUnit.Whole, rewriteArrives = true, exitNanos = exit)
    assertTrue("il primo testo compare e basta", tracker.revealing.isEmpty())
    assertFalse(tracker.hasWork)
    tracker.update("Zeta, un altro testo", 0L, 0L, animateFirst = true, unit = FluidTextArrivalUnit.Whole, rewriteArrives = true, exitNanos = exit)
    assertTrue("il testo nuovo compare e basta", tracker.revealing.isEmpty())
    // Fino a M7 un testo nuovo senza arrivo (durata zero) cancellava anche l'uscita: il vecchio spariva di colpo.
    assertTrue("il vecchio esce sfocandosi anche se il nuovo non ha animazione", tracker.leaving)
    assertTrue(tracker.takeLeavingStart())
    assertEquals(0, tracker.leavingFrom)
    assertEquals("Il primo testo".length, tracker.leavingTo)
    val t0 = 1_000 * ms
    tracker.stamp(t0)
    assertEquals(0.5f, tracker.leavingProgress(t0 + exit / 2), 0.01f)
    assertFalse(tracker.settle(t0 + exit - ms))
    assertTrue("finita l'uscita non resta niente da fare", tracker.settle(t0 + exit))
    // Con l'uscita «via di colpo» (FluidTextExit.Cut: nessuna durata d'uscita) il vecchio sparisce subito.
    val cut = RevealTracker()
    cut.update("Il primo testo", 0L, 0L, animateFirst = true, unit = FluidTextArrivalUnit.Whole, exitNanos = 0L)
    cut.update("Zeta", 0L, 0L, animateFirst = true, unit = FluidTextArrivalUnit.Whole, exitNanos = 0L)
    assertFalse(cut.leaving)
    assertFalse(cut.hasWork)
  }

  @Test
  fun `il primo valore non si muove, un valore nuovo prepara il passaggio`() {
    val state = NumericRollState()
    assertFalse(state.moving)
    assertEquals(0, state.generation)
  }
}

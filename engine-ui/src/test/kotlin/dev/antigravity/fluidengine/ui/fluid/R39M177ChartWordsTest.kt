package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.foundation.FluidLanguage
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39 · M-177 (Pampa Mail) · TalkBack sui grafici: un riassunto per grafico, i dati uno alla volta con «Valore successivo» e
 * «Valore precedente».
 *
 * La parte **senza finestra**: come si sposta la selezione ([FluidChartSelection.step]), cosa aggiungono al riassunto le frasi
 * di [fluidDonutExtras], [fluidBarsExtras] e [fluidLineExtras], e che le parole ([FluidChartStrings]) abbiano gli stessi
 * segnaposto in italiano e in inglese. Il nodo vero (un solo punto di sosta, le azioni, niente `[unchecked]`) lo prova
 * `R39M177ChartA11yTest` nel modulo `sample`.
 */
class R39M177ChartWordsTest {

  private class Log {
    val committed = mutableListOf<Int?>()
    var taps = 0
  }

  private fun selection(index: Int?, count: Int, log: Log) =
    FluidChartSelection(index = index, commit = { log.committed += it }, onTap = { log.taps++ }, count = count)

  // --- Lo spostamento -----------------------------------------------------------------------------------------

  @Test
  fun `senza scelta il successivo parte dalla prima voce e il precedente dall'ultima`() {
    val log = Log()
    selection(null, 5, log).step(+1)
    selection(null, 5, log).step(-1)
    assertEquals(listOf<Int?>(0, 4), log.committed)
    assertEquals("un colpo aptico per scelta", 2, log.taps)
  }

  @Test
  fun `con una scelta si sposta di una voce`() {
    val log = Log()
    selection(2, 5, log).step(+1)
    selection(2, 5, log).step(-1)
    assertEquals(listOf<Int?>(3, 1), log.committed)
  }

  @Test
  fun `ai bordi non fa niente e non suona`() {
    val log = Log()
    selection(4, 5, log).step(+1)
    selection(0, 5, log).step(-1)
    assertTrue("niente da fare ai bordi", log.committed.isEmpty())
    assertEquals(0, log.taps)
  }

  @Test
  fun `canStep dice dove l'azione si offre`() {
    val log = Log()
    assertTrue(selection(null, 3, log).canStep(+1))
    assertTrue(selection(null, 3, log).canStep(-1))
    assertTrue(selection(1, 3, log).canStep(+1))
    assertTrue(selection(1, 3, log).canStep(-1))
    assertFalse("all'ultima non c'e' il successivo", selection(2, 3, log).canStep(+1))
    assertFalse("alla prima non c'e' il precedente", selection(0, 3, log).canStep(-1))
    assertFalse("senza voci non c'e' niente", selection(null, 0, log).canStep(+1))
    assertFalse(selection(null, 0, log).canStep(-1))
  }

  @Test
  fun `un solo dato si sceglie e poi non ha ne' successivo ne' precedente`() {
    val log = Log()
    selection(null, 1, log).step(+1)
    assertEquals(listOf<Int?>(0), log.committed)
    assertFalse(selection(0, 1, log).canStep(+1))
    assertFalse(selection(0, 1, log).canStep(-1))
  }

  @Test
  fun `il tocco col dito resta com'era`() {
    val log = Log()
    selection(2, 5, log).tap(2) // sulla voce scelta: la toglie
    selection(2, 5, log).tap(null) // fuori da ogni voce: la toglie
    selection(2, 5, log).tap(4) // su un'altra: la sceglie
    assertEquals(listOf<Int?>(null, null, 4), log.committed)
    assertEquals("suona solo una scelta", 1, log.taps)
  }

  @Test
  fun `la vecchia forma del costruttore senza count resta valida`() {
    val old = FluidChartSelection(index = 1, commit = {}, onTap = {})
    assertFalse("senza il numero delle voci non si sposta", old.canStep(+1))
    assertEquals(1, old.index)
  }

  // --- Le frasi del riassunto -----------------------------------------------------------------------------------

  private fun slice(label: String, value: Float, fraction: Float) =
    FluidDonutSlice(label, value, fraction, Color.Unspecified, listOf(0), false)

  private val itLocale = Locale.ITALY
  private val itWords = FluidChartStrings()
  private val enWords = FluidChartStrings.english()

  @Test
  fun `la ciambella aggiunge la fetta piu' piccola e il totale`() {
    val slices = listOf(slice("Principale", 620f, 0.62f), slice("Promozioni", 210f, 0.21f), slice("Social", 170f, 0.17f))
    val percents = listOf("62%", "21%", "17%")
    assertEquals(
      listOf("La più piccola: Social, 17%.", "Totale: 1.000."),
      fluidDonutExtras(slices, percents, itWords, itLocale, centerValue = null),
    )
    assertEquals(
      listOf("Smallest: Social, 17%.", "Total: 1,000."),
      fluidDonutExtras(slices, percents, enWords, Locale.US, centerValue = null),
    )
  }

  @Test
  fun `se il totale e' gia' nel foro non si ripete`() {
    val slices = listOf(slice("A", 3f, 0.75f), slice("B", 1f, 0.25f))
    val extras = fluidDonutExtras(slices, listOf("75%", "25%"), itWords, itLocale, centerValue = "4")
    assertEquals(listOf("La più piccola: B, 25%."), extras)
  }

  @Test
  fun `una ciambella con una sola fetta non ha una piu' piccola`() {
    val extras = fluidDonutExtras(listOf(slice("Tutto", 5f, 1f)), listOf("100%"), itWords, itLocale, centerValue = null)
    assertEquals(listOf("Totale: 5."), extras)
  }

  @Test
  fun `due fette uguali non hanno una piu' piccola`() {
    val slices = listOf(slice("A", 1f, 0.5f), slice("B", 1f, 0.5f))
    val extras = fluidDonutExtras(slices, listOf("50%", "50%"), itWords, itLocale, centerValue = "2")
    assertTrue("la piu' grande e la piu' piccola sono la stessa: niente doppione", extras.isEmpty())
  }

  @Test
  fun `le barre aggiungono il piu' basso e l'ultimo valore`() {
    val groups = listOf(FluidBarGroup("g1", listOf(1f)), FluidBarGroup("g2", listOf(5f)), FluidBarGroup("g3", listOf(3f)))
    val texts = listOf(listOf("1"), listOf("5"), listOf("3"))
    val extras = fluidBarsExtras(groups, listOf(FluidChartSeries("Mail")), texts, lowest = 0 to "1", strings = itWords, locale = itLocale)
    assertEquals(listOf("Il valore più basso: g1, 1.", "Ultimo valore: g3, 3."), extras)
  }

  @Test
  fun `le barre con piu' serie scrivono tutte le serie dell'ultima casella`() {
    val groups = listOf(FluidBarGroup("Mar", listOf(10f, 4f)), FluidBarGroup("Apr", listOf(8f, 2f)))
    val series = listOf(FluidChartSeries("Ricevute"), FluidChartSeries("Inviate"))
    val texts = listOf(listOf("10", "4"), listOf("8", "2"))
    val extras = fluidBarsExtras(groups, series, texts, lowest = null, strings = itWords, locale = itLocale)
    assertEquals(listOf("Ultimo valore: Apr, Ricevute 8, Inviate 2."), extras)
  }

  @Test
  fun `l'andamento aggiunge l'ultimo punto che ha un dato`() {
    val x = listOf("g1", "g2", "g3", "g4")
    val series = listOf(FluidChartSeries("Mail"))
    val texts = listOf(listOf<String?>("0", "1", "2", null))
    val extras = fluidLineExtras(x, series, texts, noValue = "nessun dato", strings = itWords, locale = itLocale)
    assertEquals("un buco in fondo non e' un ultimo valore", listOf("Ultimo valore: g3, 2."), extras)
  }

  @Test
  fun `l'andamento senza nessun dato non aggiunge niente`() {
    val extras = fluidLineExtras(listOf("g1", "g2"), listOf(FluidChartSeries("Mail")), listOf(listOf<String?>(null, null)), "nessun dato", itWords, itLocale)
    assertTrue(extras.isEmpty())
  }

  @Test
  fun `l'andamento con due serie scrive il buco di una serie`() {
    val x = listOf("g1", "g2")
    val series = listOf(FluidChartSeries("A"), FluidChartSeries("B"))
    val texts = listOf(listOf<String?>("1", "2"), listOf<String?>("3", null))
    val extras = fluidLineExtras(x, series, texts, noValue = "nessun dato", strings = itWords, locale = itLocale)
    assertEquals(listOf("Ultimo valore: g2, A 2, B nessun dato."), extras)
  }

  @Test
  fun `senza le frasi in piu' i testi di prima non cambiano`() {
    val labels = FluidLabels()
    val groups = listOf(FluidBarGroup("g1", listOf(1f)), FluidBarGroup("g2", listOf(5f)))
    val texts = listOf(listOf("1"), listOf("5"))
    val before = fluidBarsText(groups, listOf(FluidChartSeries("Mail")), texts, false, 1 to "5", null, labels, itLocale, "Per giorno")
    val withEmpty = fluidBarsText(groups, listOf(FluidChartSeries("Mail")), texts, false, 1 to "5", null, labels, itLocale, "Per giorno", emptyList())
    assertEquals(before.summary, withEmpty.summary)
    assertEquals(before.items, withEmpty.items)
    val withExtra = fluidBarsText(groups, listOf(FluidChartSeries("Mail")), texts, false, 1 to "5", null, labels, itLocale, "Per giorno", listOf("Extra."))
    assertTrue(withExtra.summary.contains("Extra."))
  }

  // --- Le parole ---------------------------------------------------------------------------------------------------

  private fun placeholders(text: String) = Regex("%\\d\\$[sd]").findAll(text).map { it.value }.toList().sorted()

  @Test
  fun `italiano e inglese hanno gli stessi segnaposto`() {
    val pairs = listOf(
      itWords.lowest to enWords.lowest,
      itWords.last to enWords.last,
      itWords.smallest to enWords.smallest,
      itWords.total to enWords.total,
    )
    for ((a, b) in pairs) assertEquals("$a / $b", placeholders(a), placeholders(b))
    assertNotEquals(itWords.nextValue, enWords.nextValue)
    assertNotEquals(itWords.previousValue, enWords.previousValue)
  }

  @Test
  fun `le azioni dicono Valore successivo e Valore precedente`() {
    assertEquals("Valore successivo", itWords.nextValue)
    assertEquals("Valore precedente", itWords.previousValue)
    assertEquals("Next value", enWords.nextValue)
    assertEquals("Previous value", enWords.previousValue)
  }

  @Test
  fun `la lingua sceglie le parole e la stessa lingua da' la stessa istanza`() {
    assertEquals(itWords, FluidChartStrings.of(FluidLanguage.Italian))
    assertEquals(enWords, FluidChartStrings.of(FluidLanguage.English))
    assertSame(FluidChartStrings.of(FluidLanguage.Italian), FluidChartStrings.of(FluidLanguage.Italian))
  }

  @Test
  fun `la data class tiene copy e componenti`() {
    val custom = itWords.copy(nextValue = "Avanti")
    assertEquals("Avanti", custom.nextValue)
    assertEquals(itWords.previousValue, custom.previousValue)
    val (next, previous) = custom
    assertEquals("Avanti", next)
    assertEquals("Valore precedente", previous)
  }
}

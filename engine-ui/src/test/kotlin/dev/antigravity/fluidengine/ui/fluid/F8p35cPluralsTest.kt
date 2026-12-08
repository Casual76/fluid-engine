package dev.antigravity.fluidengine.ui.fluid

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * F8.35c · Il numero davanti e il plurale giusto. Dopo «1 giorni» nella scena del periodo (F8.35b), i testi di
 * `engine-ui` che scrivevano il plurale anche per 1: il periodo dei filtri (`FluidFilterPresets.lastDays`), le regole della
 * password, le descrizioni dei grafici per TalkBack. Con 1 il singolare, con gli altri numeri il plurale di prima, in
 * italiano e in inglese.
 */
class F8p35cPluralsTest {
  /** R36 · Le parole di serie sono quelle della lingua della JVM: la prova le vuole italiane (vedi [ItalianDefaultLocale]). */
  @get:Rule
  val italianLocale = ItalianDefaultLocale()

  private val itl = Locale.ITALIAN
  private val en = Locale.US
  private val italian = FluidLabels()
  private val english = FluidLabels.english()

  @Test fun `il periodo dei filtri dice 1 giorno`() {
    val labels = FluidFilterPresets.lastDays(days = listOf(1, 7, 30)).values.map { it.label }
    assertEquals(listOf("1 giorno", "7 giorni", "30 giorni", "Altro"), labels)
    // In inglese, con l'etichetta che l'engine da' adesso (solo verde: la funzione e' nuova).
    val english = FluidFilterPresets.lastDays(label = "Period", days = listOf(1, 7), dayLabel = FluidFilterPresets::englishDaysLabel, other = "Other")
    assertEquals(listOf("1 day", "7 days", "Other"), english.values.map { it.label })
  }

  @Test fun `le regole della password con 1 carattere`() {
    val ita = FluidSpecialFieldLabels()
    assertEquals("Almeno 1 carattere", ita.ruleMinLength(1))
    assertEquals("Al massimo 1 carattere", ita.ruleMaxLength(1))
    assertEquals("Non più di 1 carattere uguale di fila", ita.ruleMaxConsecutive(1))
    assertEquals("Almeno 8 caratteri", ita.ruleMinLength(8))
    assertEquals("Non più di 2 caratteri uguali di fila", ita.ruleMaxConsecutive(2))
    val eng = FluidSpecialFieldLabels.English
    assertEquals("At least 1 character", eng.ruleMinLength(1))
    assertEquals("At most 1 character", eng.ruleMaxLength(1))
    assertEquals("No more than 1 identical character in a row", eng.ruleMaxConsecutive(1))
    assertEquals("At least 8 characters", eng.ruleMinLength(8))
  }

  @Test fun `un grafico a barre con una voce sola`() {
    val one = listOf(FluidBarGroup("Lavoro", listOf(412f)))
    val bars = fluidBarsText(one, listOf(FluidChartSeries("Mail")), listOf(listOf("412")), stacked = false,
      highest = 0 to "412", scaleLabel = null, labels = italian, locale = itl, title = null)
    assertEquals("Grafico a barre, 1 voce. Il valore più alto: Lavoro, 412.", bars.summary)
    val stacked = fluidBarsText(one, listOf(FluidChartSeries("Mail")), listOf(listOf("412")), stacked = true,
      highest = 0 to "412", scaleLabel = null, labels = english, locale = en, title = null)
    assertEquals("Stacked bar chart, 1 item. Highest value: Lavoro, 412.", stacked.summary)
  }

  @Test fun `una ripartizione in una parte sola`() {
    val slices = (fluidDonutLayout(listOf(FluidChartEntry("Principale", 620f))) as FluidDonutLayout.Ready).slices
    val ita = fluidDonutText(slices, listOf("620"), listOf("100%"), italian, itl, null, null, null)
    assertEquals("Ripartizione in 1 parte. La più grande: Principale, 100%.", ita.summary)
    val eng = fluidDonutText(slices, listOf("620"), listOf("100%"), english, en, null, null, null)
    assertEquals("Breakdown in 1 part. The largest: Principale, 100%.", eng.summary)
  }

  @Test fun `un andamento con un punto solo`() {
    val ita = fluidLineText(listOf("1 mar"), listOf(FluidChartSeries("Mail")), listOf(listOf("10")),
      range = null, scaleLabel = null, labels = italian, locale = itl, title = null)
    assertEquals("Andamento, 1 punto, 1 mar.", ita.summary)
    val eng = fluidLineText(listOf("Mar 1"), listOf(FluidChartSeries("Mail")), listOf(listOf("10")),
      range = null, scaleLabel = null, labels = english, locale = en, title = null)
    assertEquals("Trend, 1 point, Mar 1.", eng.summary)
  }
}

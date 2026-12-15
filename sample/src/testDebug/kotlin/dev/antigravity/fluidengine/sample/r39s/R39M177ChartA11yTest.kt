package dev.antigravity.fluidengine.sample.r39s

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidBarChart
import dev.antigravity.fluidengine.ui.fluid.FluidBarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidChartEntry
import dev.antigravity.fluidengine.ui.fluid.FluidChartLegend
import dev.antigravity.fluidengine.ui.fluid.FluidChartLegendItem
import dev.antigravity.fluidengine.ui.fluid.FluidChartSeries
import dev.antigravity.fluidengine.ui.fluid.FluidDonutChart
import dev.antigravity.fluidengine.ui.fluid.FluidLabels
import dev.antigravity.fluidengine.ui.fluid.FluidLineChart
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidChartLocale
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · M-177 (Pampa Mail, F8.6) · I grafici e TalkBack.
 *
 * Prima ogni punto o voce era un nodo `[button] … [unchecked]`: 30 o 365 fermate. Ora ogni grafico e' **un nodo solo**, con
 * il riassunto (nome, quanti dati, minimo, massimo, ultimo valore; il totale per la ciambella), e i dati si esplorano con due
 * azioni, «Valore successivo» e «Valore precedente», che spostano la selezione e la annunciano nello stato del nodo. Il tocco
 * col dito resta com'era. Nessun segno di dato porta `Selected` o `ToggleableState`: e' da li' che TalkBack leggeva
 * «unchecked». La legenda che l'app rende interattiva resta un nodo per voce, con lo stato vero.
 *
 * Le fermate si contano sull'albero **unito** (quello di TalkBack): i nodi che hanno un testo, una descrizione, un ruolo o
 * un'azione e che non sono nascosti.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-xhdpi")
class R39M177ChartA11yTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private val days = List(30) { "g${it + 1}" }

  /** La selezione che l'app riceve, per vedere dove portano le azioni e il tocco. */
  private val log = mutableListOf<Int?>()

  private fun show(english: Boolean = false, content: @Composable () -> Unit) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(
          LocalFluidLabels provides (if (english) FluidLabels.english() else FluidLabels()),
          LocalFluidChartLocale provides (if (english) Locale.US else Locale.ITALIAN),
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f),
        ) { content() }
      }
    }
    compose.waitForIdle()
  }

  @Composable
  private fun controlledLine(description: String) {
    var selected by remember { mutableStateOf<Int?>(null) }
    FluidLineChart(
      series = listOf(FluidChartSeries("Mail")),
      points = listOf(List(30) { (it % 7).toFloat() }),
      xLabels = days,
      contentDescription = description,
      selectedIndex = selected,
      onSelectedChange = { selected = it; log += it },
      modifier = Modifier.testTag("grafico"),
    )
  }

  private val everyNode = SemanticsMatcher("ogni nodo") { true }

  /** Le fermate di TalkBack: i nodi dell'albero unito con qualcosa da dire o da fare, non nascosti. */
  private fun stops(): List<SemanticsNode> = compose.onAllNodes(
    SemanticsMatcher("una fermata") { node ->
      val c = node.config
      !c.contains(SemanticsProperties.HideFromAccessibility) &&
        (c.contains(SemanticsProperties.ContentDescription) || c.contains(SemanticsProperties.Text) ||
          c.contains(SemanticsProperties.Role) || c.contains(SemanticsActions.OnClick) ||
          c.contains(SemanticsActions.CustomActions))
    },
  ).fetchSemanticsNodes()

  private fun assertFewStops(what: String): SemanticsNode {
    val stops = stops()
    assertTrue("$what: ${stops.size} fermate per TalkBack, al piu' 12", stops.size in 1..12)
    return stops.first { it.config.contains(SemanticsProperties.ContentDescription) }
  }

  /** Su nessun nodo dell'albero (unito o no) un segno di dato dice `Selected` o `ToggleableState`: da li' veniva «unchecked». */
  private fun assertNoCheckableMarks(what: String) {
    for (unmerged in listOf(false, true)) {
      compose.onAllNodes(everyNode, useUnmergedTree = unmerged).fetchSemanticsNodes().forEach { node ->
        assertTrue("$what: un nodo ha lo stato Selected (letto «unchecked» da TalkBack)", !node.config.contains(SemanticsProperties.Selected))
        assertTrue("$what: un nodo ha ToggleableState", !node.config.contains(SemanticsProperties.ToggleableState))
      }
    }
  }

  private fun summary(node: SemanticsNode): String = node.config[SemanticsProperties.ContentDescription].joinToString(" ")

  private fun customActions(node: SemanticsNode): List<CustomAccessibilityAction> =
    node.config.getOrNull(SemanticsActions.CustomActions) ?: emptyList()

  private fun perform(label: String) {
    val node = stops().first { customActions(it).isNotEmpty() }
    val action = customActions(node).first { it.label == label }
    compose.runOnUiThread { action.action() }
    compose.waitForIdle()
  }

  private fun state(): String? =
    stops().first { it.config.contains(SemanticsProperties.ContentDescription) }.config.getOrNull(SemanticsProperties.StateDescription)

  // --- Andamento -------------------------------------------------------------------------------------------------

  @Test fun unAndamentoDiTrentaPuntiEUnaFermataConIlRiassuntoInItaliano() {
    show { controlledLine("Mail al giorno") }
    val node = assertFewStops("andamento")
    assertEquals(
      "Mail al giorno. Andamento, 30 punti, da g1 a g30. Minimo 0, massimo 6. Ultimo valore: g30, 1.",
      summary(node),
    )
    assertNoCheckableMarks("andamento")
  }

  @Test fun unAndamentoDiTrentaPuntiEUnaFermataConIlRiassuntoInInglese() {
    show(english = true) { controlledLine("Mail per day") }
    val node = assertFewStops("line chart")
    assertEquals(
      "Mail per day. Trend, 30 points, from g1 to g30. Minimum 0, maximum 6. Latest value: g30, 1.",
      summary(node),
    )
  }

  @Test fun leAzioniSuccessivoEPrecedenteSpostanoLaSelezioneELaAnnunciano() {
    show { controlledLine("Mail al giorno") }
    val node = assertFewStops("andamento")
    assertEquals(
      setOf("Valore successivo", "Valore precedente"),
      customActions(node).map { it.label }.toSet(),
    )
    assertNull("niente e' selezionato: nessuna parola «selezionato»", state())
    perform("Valore successivo")
    perform("Valore successivo")
    perform("Valore successivo")
    assertEquals(listOf<Int?>(0, 1, 2), log)
    assertEquals("la selezione e' annunciata nello stato del nodo", "g3: 2", state())
    perform("Valore precedente")
    assertEquals(listOf<Int?>(0, 1, 2, 1), log)
    assertEquals("g2: 1", state())
  }

  @Test fun inEnglishLeAzioniSiChiamanoNextEPreviousValue() {
    show(english = true) { controlledLine("Mail per day") }
    val node = assertFewStops("line chart")
    assertEquals(setOf("Next value", "Previous value"), customActions(node).map { it.label }.toSet())
  }

  @Test fun ilTocco_colDito_resta_comeEra() {
    show { controlledLine("Mail al giorno") }
    compose.onNodeWithTag("grafico").performTouchInput { click(center) }
    compose.waitForIdle()
    assertTrue("un tocco sul grafico sceglie un punto: $log", log.size == 1 && log.single() != null)
    assertTrue("il punto scelto sta a meta' del grafico: $log", log.single()!! in 8..22)
  }

  // --- Barre ------------------------------------------------------------------------------------------------------

  private val bars = days.mapIndexed { i, label -> FluidBarGroup(label, listOf((i % 5 + 1).toFloat())) }

  @Test fun leBarreVerticaliSonoUnaFermataSola() {
    show {
      FluidBarChart(groups = bars, series = listOf(FluidChartSeries("Mail")), contentDescription = "Per giorno")
    }
    val node = assertFewStops("barre verticali")
    assertEquals(
      "Per giorno. Grafico a barre, 30 voci. Il valore più alto: g5, 5. Il valore più basso: g1, 1. Ultimo valore: g30, 5.",
      summary(node),
    )
    assertNoCheckableMarks("barre verticali")
    assertEquals(setOf("Valore successivo", "Valore precedente"), customActions(node).map { it.label }.toSet())
  }

  @Test fun leBarreOrizzontaliSonoUnaFermataSola() {
    show {
      FluidBarChart(groups = bars, series = listOf(FluidChartSeries("Mail")), horizontal = true, contentDescription = "Per giorno")
    }
    val node = assertFewStops("barre orizzontali")
    assertEquals(
      "Per giorno. Grafico a barre, 30 voci. Il valore più alto: g5, 5. Il valore più basso: g1, 1. Ultimo valore: g30, 5.",
      summary(node),
    )
    assertNoCheckableMarks("barre orizzontali")
    assertEquals(setOf("Valore successivo", "Valore precedente"), customActions(node).map { it.label }.toSet())
  }

  // --- Ciambella --------------------------------------------------------------------------------------------------

  private val slices = listOf(FluidChartEntry("Principale", 62f), FluidChartEntry("Promozioni", 21f), FluidChartEntry("Social", 17f))

  @Test fun laCiambellaEUnaFermataConIlTotale() {
    show { FluidDonutChart(entries = slices, contentDescription = "Arrivi per categoria") }
    val node = assertFewStops("ciambella")
    assertEquals(
      "Arrivi per categoria. Ripartizione in 3 parti. La più grande: Principale, 62%. La più piccola: Social, 17%. Totale: 100.",
      summary(node),
    )
    assertNoCheckableMarks("ciambella")
    assertEquals(setOf("Valore successivo", "Valore precedente"), customActions(node).map { it.label }.toSet())
  }

  @Test fun laCiambellaInEnglish() {
    show(english = true) { FluidDonutChart(entries = slices, contentDescription = "Arrivals by category") }
    val node = assertFewStops("donut")
    assertEquals(
      "Arrivals by category. Breakdown in 3 parts. The largest: Principale, 62%. Smallest: Social, 17%. Total: 100.",
      summary(node),
    )
  }

  @Test fun leAzioniMuovonoLaSelezioneDellaCiambellaFettaPerFetta() {
    show {
      var selected by remember { mutableStateOf<Int?>(null) }
      FluidDonutChart(
        entries = slices, contentDescription = "Arrivi per categoria",
        selectedIndex = selected, onSelectedChange = { selected = it; log += it },
      )
    }
    perform("Valore successivo")
    perform("Valore successivo")
    assertEquals(listOf<Int?>(0, 1), log)
    assertEquals("Promozioni: 21, 21%", state())
    perform("Valore precedente")
    assertEquals(listOf<Int?>(0, 1, 0), log)
    assertEquals("Principale: 62, 62%", state())
  }

  // --- La legenda --------------------------------------------------------------------------------------------------

  @Test fun laLegendaCheTocchiResteUnNodoPerVoceConLoStatoVero() {
    val items = listOf(FluidChartLegendItem("Ricevute"), FluidChartLegendItem("Inviate"), FluidChartLegendItem("Bozze"))
    show {
      FluidChartLegend(items = items, selectedIndex = 1, onItemClick = { log += it }, modifier = Modifier.testTag("legenda"))
    }
    val stops = stops().filter { it.config.contains(SemanticsActions.OnClick) }
    assertEquals("una fermata per voce", 3, stops.size)
    assertNoCheckableMarks("legenda")
    val states = stops.map { it.config.getOrNull(SemanticsProperties.StateDescription) }
    assertEquals("solo la voce scelta dice «selezionato»", listOf(null, "Selezionato", null), states)
    assertNotNull(stops.first().config[SemanticsActions.OnClick])
  }
}

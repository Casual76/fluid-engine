package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.lang.reflect.Modifier as JvmModifier
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R36 · FW-08 (FluidWeather) · La fascia di un andamento ([FluidChartBand]: minimo–massimo, P10–P90, un intervallo) su
 * [FluidLineChart].
 *
 * I conti sono puri ([fluidBandRuns], [fluidBandValues], [fluidBandFill]): un valore non finito e' un buco, liste di
 * lunghezze diverse si tagliano alla piu' corta (e alle caselle del grafico), basso e alto scambiati si rimettono in
 * ordine. Ne esce solo geometria finita: nessun crash e nessun tracciato con un NaN dentro. La firma della R35 resta
 * intera e visibile, e si sceglie la nuova solo scrivendo `bands`.
 */
class R36CloseL2ChartBandTest {

  private fun FluidBandRun.triples(): List<Triple<Int, Float, Float>> = indices.indices.map { Triple(indices[it], lower[it], upper[it]) }

  @Test
  fun `FW-08 una fascia piena e' un tratto solo, nell'ordine delle caselle`() {
    val runs = fluidBandRuns(lower = listOf(1f, 2f, 3f), upper = listOf(4f, 5f, 6f), count = 3)
    assertEquals(1, runs.size)
    assertArrayEquals(intArrayOf(0, 1, 2), runs[0].indices)
    assertArrayEquals(floatArrayOf(1f, 2f, 3f), runs[0].lower, 0f)
    assertArrayEquals(floatArrayOf(4f, 5f, 6f), runs[0].upper, 0f)
  }

  @Test
  fun `FW-08 un valore non finito e' un buco che spezza la fascia`() {
    val runs = fluidBandRuns(
      lower = listOf(1f, Float.NaN, 3f, 4f, 5f, 6f),
      upper = listOf(2f, 2f, 4f, Float.POSITIVE_INFINITY, 6f, 7f),
      count = 6,
    )
    assertEquals(listOf(listOf(Triple(0, 1f, 2f)), listOf(Triple(2, 3f, 4f)), listOf(Triple(4, 5f, 6f), Triple(5, 6f, 7f))), runs.map { it.triples() })
    val negative = fluidBandRuns(listOf(Float.NEGATIVE_INFINITY, 1f), listOf(0f, 2f), 2)
    assertEquals(listOf(listOf(Triple(1, 1f, 2f))), negative.map { it.triples() })
    assertTrue(fluidBandRuns(listOf(Float.NaN, Float.NaN), listOf(Float.NaN, 1f), 2).isEmpty())
  }

  @Test
  fun `FW-08 liste di lunghezze diverse si tagliano alla piu' corta e alle caselle del grafico`() {
    assertEquals(listOf(0, 1), fluidBandRuns(listOf(1f, 2f, 3f), listOf(4f, 5f), 3).single().indices.toList())
    assertEquals(listOf(0, 1), fluidBandRuns(listOf(1f, 2f), listOf(4f, 5f, 6f), 3).single().indices.toList())
    assertEquals(listOf(0, 1), fluidBandRuns(listOf(1f, 2f, 3f), listOf(4f, 5f, 6f), 2).single().indices.toList())
    assertTrue(fluidBandRuns(emptyList(), listOf(1f), 3).isEmpty())
    assertTrue(fluidBandRuns(listOf(1f), listOf(2f), 0).isEmpty())
    assertTrue(fluidBandRuns(listOf(1f), listOf(2f), -4).isEmpty())
  }

  @Test
  fun `FW-08 basso e alto scambiati si rimettono in ordine`() {
    val run = fluidBandRuns(listOf(5f, 1f), listOf(2f, 3f), 2).single()
    assertArrayEquals(floatArrayOf(2f, 1f), run.lower, 0f)
    assertArrayEquals(floatArrayOf(5f, 3f), run.upper, 0f)
  }

  @Test
  fun `FW-08 la scala comprende i valori finiti delle fasce e niente altro`() {
    val bands = listOf(
      FluidChartBand(lower = listOf(-3f, Float.NaN, 0f, 100f), upper = listOf(10f, 12f, Float.NEGATIVE_INFINITY, 200f)),
      FluidChartBand(lower = listOf(1f), upper = listOf(2f, 99f)),
    )
    // La quarta casella non c'e' nel grafico (tre etichette): 100 e 200 non allargano la scala.
    assertEquals(listOf(-3f, 10f, 1f, 2f), fluidBandValues(bands, count = 3))
    assertTrue(fluidBandValues(emptyList(), 3).isEmpty())
    assertTrue(fluidBandValues(bands, 0).isEmpty())
    assertTrue(fluidBandValues(bands, 3).all { it.isFinite() })
  }

  @Test
  fun `FW-08 il colore di serie e' quello della prima serie, con l'opacita' della fascia`() {
    val series = Color(0xFF3366CC)
    val unspecified = fluidBandFill(FluidChartBand(listOf(1f), listOf(2f)), series)
    assertEquals(series.copy(alpha = FluidChartDefaults.BandAlpha), unspecified)
    val red = fluidBandFill(FluidChartBand(listOf(1f), listOf(2f), color = Color.Red, alpha = 0.5f), series)
    assertEquals(Color.Red.copy(alpha = 0.5f), red)
    // Un colore gia' trasparente si moltiplica, non si sovrascrive.
    val half = fluidBandFill(FluidChartBand(listOf(1f), listOf(2f), color = Color.Red.copy(alpha = 0.5f), alpha = 0.5f), series)
    assertEquals(0.25f, half.alpha, 0.01f)
    // Opacita' fuori scala o non finita: dentro 0..1, mai NaN.
    assertEquals(1f, fluidBandFill(FluidChartBand(listOf(1f), listOf(2f), alpha = 3f), series).alpha, 0f)
    assertEquals(0f, fluidBandFill(FluidChartBand(listOf(1f), listOf(2f), alpha = -1f), series).alpha, 0f)
    assertEquals(FluidChartDefaults.BandAlpha, fluidBandFill(FluidChartBand(listOf(1f), listOf(2f), alpha = Float.NaN), series).alpha, 0.01f)
    // Senza serie da cui prendere il colore (la lista vuota mostra il messaggio, ma la funzione non deve cadere).
    assertTrue(fluidBandFill(FluidChartBand(listOf(1f), listOf(2f)), Color.Unspecified).alpha.isFinite())
  }

  // --- Le firme ---------------------------------------------------------------------------------------------------

  /** Mai eseguita: deve solo compilare. Le chiamate della R35 (per nome e per posizione) e quella nuova con `bands`. */
  @Suppress("unused")
  @Composable
  private fun signatures(series: List<FluidChartSeries>, points: List<List<Float?>>, x: List<String>) {
    FluidLineChart(series, points, x)
    FluidLineChart(series, points, x, Modifier)
    FluidLineChart(series = series, points = points, xLabels = x, fill = true, startAtZero = false)
    FluidLineChart(
      series, points, x, Modifier, false, true, null, null, true, 180.dp, null, null, null, null, true, null, null,
      FluidChartRangeHighlight.Signed,
    )
    FluidLineChart(series = series, points = points, xLabels = x, bands = listOf(FluidChartBand(listOf(1f), listOf(2f))))
    FluidLineChart(
      series, points, x, Modifier, false, true, null, null, true, 180.dp, null, null, null, null, true, null, null,
      FluidChartRangeHighlight.Signed, emptyList(),
    )
  }

  @Test
  fun `FW-08 la firma della R35 resta pubblica e identica sul JVM, accanto a quella con bands`() {
    val overloads = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidChartsKt").declaredMethods
      .filter { it.name.startsWith("FluidLineChart") && JvmModifier.isPublic(it.modifiers) }
    // I parametri dichiarati, prima del Composer che il compilatore di Compose aggiunge.
    val params = overloads.map { m -> m.parameterTypes.takeWhile { it != Composer::class.java }.map { it.simpleName } }
    val r35 = listOf(
      "List", "List", "List", "Modifier", "boolean", "boolean", "Function1", "String", "boolean", "float", "Integer",
      "Function1", "String", "String", "boolean", "Function1", "Function2", "FluidChartRangeHighlight",
    )
    assertEquals("due firme: $params", 2, overloads.size)
    assertTrue("la firma della R35: $params", r35 in params)
    assertTrue("la firma con bands: $params", r35 + "List" in params)
  }
}

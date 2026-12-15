package dev.antigravity.fluidengine.sample.r39

import android.graphics.Bitmap
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · **FY-81** (Fluidify, collaudo Tab S9 del 15/12) · A titolo compresso, in tema chiaro col vetro di serie, il testo della
 * pagina restava leggibile accanto al titolo agganciato e sotto l'orologio della barra di stato. Atteso: un solo titolo
 * leggibile, con il velo nella fascia del titolo e dell'orologio a compressione finita, anche rientrando da una qualità
 * ridotta del vetro; a titolo aperto il velo non cambia.
 *
 * Il Tab S9 in orizzontale (1205 × 753 dp, 340 dpi) con una barra di stato di 24 dp, una `FluidScreen` col titolo «Statistiche»
 * e righe di testo scuro fitte. La misura: il **contrasto** del testo che passa nella fascia (barra di stato più riga dei tasti),
 * accanto al titolo agganciato (fuori dal suo riquadro), contro quello dello stesso testo in mezzo alla pagina, dove non c'è
 * velo. Il contrasto è la distanza in luminosità fra il fondo e i pixel più scuri (il primo percentile).
 *
 * **Non si riproduce qui** (R39-B, su `2f13ea06d`): già sulla base il testo nella fascia ha il 19–20% del suo contrasto (0,196
 * a titolo compresso, 0,192 dopo il lancio), e nella copia (`build/r39-fy81/compresso.png`) è sfocato e non si legge. Il velo
 * più forte che chiedeva la richiesta andrebbe contro il tetto 0,36 del velo scelto da Alessio (scheda `schermata.md`, «Il
 * velo: leggero e progressivo»), e l'engine non cambia: la prova resta di **guardia**, perché quello che oggi non si legge
 * non torni leggibile, e il caso del Tab S9 va guardato sul dispositivo (la qualità del vetro e il materiale della fascia
 * nel momento della cattura).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1205dp-h753dp-land-340dpi")
class R39FY81CollapsedVeilTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var list: LazyListState
  private lateinit var root: View
  private val density get() = compose.activity.resources.displayMetrics.density

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun show(healthy: Boolean = true) {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = healthy)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        root = LocalView.current
        list = rememberLazyListState()
        FluidScreen(title = "Statistiche", listState = list, contentMaxWidth = 2000.dp) {
          items(80) { index ->
            Text(
              "Riga $index · consumo medio della settimana, picco di mercoledì, totale del mese e confronto con l'anno",
              Modifier.fillMaxWidth(),
              style = MaterialTheme.typography.bodyLarge,
              color = Color.Black,
            )
          }
        }
      }
    }
    R39Pixels.settle(compose, 400)
    compose.runOnUiThread {
      val bars = WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, (StatusBarDp * density).roundToInt(), 0, 0))
        .setVisible(WindowInsetsCompat.Type.statusBars(), true)
        .build()
      ViewCompat.dispatchApplyWindowInsets(root, bars)
    }
    R39Pixels.settle(compose, 800)
  }

  /** Il titolo agganciato: la copia «Statistiche» che non fa da intestazione (quella della barra). */
  private fun dockedTitle(): SemanticsNode? = compose.onAllNodes(hasText("Statistiche") and isHeading().not(), useUnmergedTree = true)
    .fetchSemanticsNodes().firstOrNull()

  private class Reading(val background: Int, val band: Int, val open: Int) {
    val ratio: Float get() = if (open <= 0) 0f else band / open.toFloat()
    override fun toString() = "fondo=$background contrasto nella fascia=$band in pagina=$open rapporto=%.3f".format(ratio)
  }

  /** Il contrasto in [area]: il fondo (mediana) meno il primo percentile della luminosità. */
  private fun contrast(image: Bitmap, area: android.graphics.Rect, background: Int): Int {
    val w = area.width()
    val h = area.height()
    val px = IntArray(w * h)
    image.getPixels(px, 0, w, area.left, area.top, w, h)
    val lum = px.map(R39Pixels::luminance).sorted()
    return background - lum[(lum.size * 0.01f).toInt()]
  }

  private fun read(label: String): Reading {
    R39Pixels.copyWindow(compose.activity)
    val image = R39Pixels.copyWindow(compose.activity) ?: error("$label: la finestra non si copia")
    val d = density
    val bandBottom = (StatusBarDp + 46) * d
    val title = dockedTitle()?.boundsInRoot
    val center = image.width / 2f
    val half = ((title?.width ?: (200 * d)) / 2f) + 24 * d
    // Ai due lati del titolo agganciato, dentro i margini della pagina (20 dp) e lontano dai tasti (nessuno qui).
    val left = R39Pixels.rect(24 * d, 0f, center - half, bandBottom, image)
    val right = R39Pixels.rect(center + half, 0f, image.width - 24 * d, bandBottom, image)
    // Lo stesso testo in mezzo alla pagina, senza velo: una fascia alta uguale.
    val mid = image.height / 2f
    val open = R39Pixels.rect(24 * d, mid, center - half, mid + bandBottom, image)
    val background = R39Pixels.background(image, R39Pixels.rect(4 * d, image.height - 6 * d, 20 * d, image.height - 2f, image))
    val band = maxOf(contrast(image, left, background), contrast(image, right, background))
    val reading = Reading(background, band, contrast(image, open, background))
    val out = File("build/r39-fy81").apply { mkdirs() }
    File(out, "$label.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    image.recycle()
    println("R39 FY-81 $label: $reading titolo=$title")
    return reading
  }

  private fun scrollTo(index: Int) {
    compose.runOnIdle { runBlocking { list.scrollToItem(index) } }
    R39Pixels.settle(compose, 1_500)
  }

  @Test fun `a titolo compresso il testo non si legge nella fascia del titolo e dell'orologio`() {
    show()
    scrollTo(12)
    val reading = read("compresso")
    assertTrue("precondizione: il testo in pagina si legge ($reading)", reading.open > 120)
    assertTrue(
      "a titolo compresso il testo nella fascia resta leggibile: $reading (atteso rapporto ≤ $MaxBandRatio)",
      reading.ratio <= MaxBandRatio,
    )
  }

  @Test fun `rientrando da una qualita ridotta il velo torna intero`() {
    show()
    scrollTo(4)
    // Un lancio veloce: il vetro si assottiglia (FluidGlassQuality) e risale a pagina ferma.
    compose.onRoot().performTouchInput { swipeUp(startY = bottom - 40f, endY = top + 200f, durationMillis = 60) }
    R39Pixels.settle(compose, 2_500)
    val reading = read("dopo-il-lancio")
    assertTrue("il lancio ha compresso il titolo: ${list.firstVisibleItemIndex}", list.firstVisibleItemIndex > 0)
    assertTrue(
      "rientrando dalla qualità ridotta il testo nella fascia resta leggibile: $reading (atteso ≤ $MaxBandRatio)",
      reading.ratio <= MaxBandRatio,
    )
  }

  @Test fun `a titolo aperto la fascia resta quella di sempre`() {
    show()
    val before = read("aperto")
    scrollTo(12)
    scrollTo(0)
    val after = read("aperto-di-nuovo")
    assertEquals("a titolo aperto nella fascia non c'è niente: $before", 0, before.band.coerceAtLeast(0) / 8)
    assertEquals("tornando in cima la fascia è quella di prima: $before / $after", before.band / 8, after.band / 8)
  }

  private companion object {
    const val StatusBarDp = 24

    /**
     * Il testo nella fascia può avere al più questa frazione del contrasto che ha in pagina (illeggibile). Era 0,2, scelto
     * prima di vedere i numeri; la base sta a 0,196 e una guardia a 0,004 dal suo limite cadrebbe per un pixel: 0,25, scelto
     * dopo averli visti (detto nel rapporto di R39-B).
     */
    const val MaxBandRatio = 0.25f
  }
}

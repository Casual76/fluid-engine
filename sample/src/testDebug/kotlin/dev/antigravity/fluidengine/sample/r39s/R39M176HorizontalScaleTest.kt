package dev.antigravity.fluidengine.sample.r39s

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidBarChart
import dev.antigravity.fluidengine.ui.fluid.FluidBarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidChartSeries
import dev.antigravity.fluidengine.ui.fluid.FluidLabels
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidChartLocale
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · M-176 (Pampa Mail, F8.6) · `FluidBarChart(horizontal = true)` metteva lo `0` della scala sotto la colonna delle
 * etichette, non all'origine delle barre.
 *
 * Si disegna il grafico (barre di un rosso netto su bianco), si legge la finestra con PixelCopy e si confronta dove stanno le
 * barre con dove stanno i numeri della scala: lo zero deve cadere dove cominciano le barre, il massimo dove finisce la pista; e
 * con i valori negativi lo zero in mezzo deve cadere dove le barre cambiano verso.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi")
class R39M176HorizontalScaleTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private val red = Color(0xFFD00000)

  private fun show(groups: List<FluidBarGroup>) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }, systemBars = false) {
        CompositionLocalProvider(
          LocalFluidLabels provides FluidLabels(),
          LocalFluidChartLocale provides Locale.ITALIAN,
          // Il grafico nasce intero, senza ingresso: si misura la geometria a riposo.
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f),
        ) {
          Box(Modifier.fillMaxSize().background(Color.White).padding(8.dp)) {
            FluidBarChart(
              groups = groups,
              series = listOf(FluidChartSeries("Mail", red)),
              horizontal = true,
              valueText = { it.toInt().toString() },
            )
          }
        }
      }
    }
    compose.waitForIdle()
  }

  /** Il riquadro di un numero della scala (il testo, nascosto a TalkBack ma presente nell'albero). */
  private fun label(text: String): Rect =
    // Il valore scritto sulla barra puo' avere lo stesso testo (100 e 100): la scala e' la riga piu' in basso.
    compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().maxBy { it.boundsInRoot.top }.boundsInRoot

  private fun isRed(argb: Int): Boolean =
    ((argb shr 16) and 0xFF) in 0xC0..0xE0 && ((argb shr 8) and 0xFF) < 0x20 && (argb and 0xFF) < 0x20

  /** Il centro della prima barra: 8 dp di margine, e a meta' della prima riga di 48 dp (a 2 px per dp). */
  private val firstBarY = 64

  /** I pixel rossi di una fascia di righe: da dove a dove (in pixel) si estendono le barre. */
  private fun redSpan(bitmap: Bitmap, fromY: Int, toY: Int): Pair<Int, Int> {
    var left = Int.MAX_VALUE
    var right = -1
    for (y in fromY until toY) for (x in 0 until bitmap.width) {
      if (isRed(bitmap.getPixel(x, y))) {
        if (x < left) left = x
        if (x > right) right = x
      }
    }
    check(right >= 0) { "nessuna barra rossa nella fascia $fromY..$toY" }
    return left to right
  }

  @Test fun loZeroDellaScalaStaAllInizioDelleBarreEIlMassimoAllaFineDellaPista() {
    show(listOf(FluidBarGroup("Lavoro", listOf(100f)), FluidBarGroup("Casa", listOf(40f))))
    val bitmap = windowBitmap()
    // La prima barra e' piena (il valore e' il massimo della scala): occupa tutta la pista.
    val zero = label("0")
    val max = label("100")
    val firstBar = redSpan(bitmap, firstBarY - 4, firstBarY + 4)
    println("R39M176 pista delle barre: ${firstBar.first}..${firstBar.second} px; «0» a sinistra ${zero.left}; «100» a destra ${max.right}")
    assertEquals("lo 0 della scala sta all'inizio delle barre", firstBar.first.toFloat(), zero.left, 4f)
    assertEquals("il massimo sta alla fine della pista", firstBar.second.toFloat() + 1f, max.right, 4f)
  }

  @Test fun conIValoriNegativiLoZeroInMezzoStaDoveLeBarreCambianoVerso() {
    show(listOf(FluidBarGroup("Entrate", listOf(100f)), FluidBarGroup("Uscite", listOf(-60f))))
    val bitmap = windowBitmap()
    assertTrue(
      "deve esserci un numero «0» sulla scala, dove lo zero e' in mezzo",
      compose.onAllNodes(hasText("0"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(),
    )
    val zero = label("0")
    // La barra delle entrate parte dallo zero e arriva alla fine della pista: il suo bordo sinistro e' lo zero.
    val income = redSpan(bitmap, firstBarY - 4, firstBarY + 4)
    println("R39M176 barra positiva: ${income.first}..${income.second} px; centro dello «0» ${zero.center.x}")
    assertEquals("lo 0 della scala sta dove la barra positiva parte", income.first.toFloat(), zero.center.x, 4f)
  }

  private fun windowBitmap(): Bitmap {
    compose.waitForIdle()
    val window = compose.activity.window
    val content = window.findViewById<View>(android.R.id.content)
    val location = IntArray(2)
    content.getLocationInWindow(location)
    val bounds = android.graphics.Rect(location[0], location[1], location[0] + content.width, location[1] + content.height)
    val bitmap = Bitmap.createBitmap(bounds.width(), bounds.height(), Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread {
      PixelCopy.request(window, bounds, bitmap, { result = it }, Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("acquisizione della finestra", PixelCopy.SUCCESS, result)
    return bitmap
  }
}

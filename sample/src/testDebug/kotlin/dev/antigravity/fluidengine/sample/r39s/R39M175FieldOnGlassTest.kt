@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasIsGlass
import dev.antigravity.fluidengine.ui.fluid.fluidTextFieldWellColor
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlin.math.pow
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
 * R39 · M-175 (Pampa Mail, F8.6) · `FluidTextField` dentro `FluidListGroup` sul vetro.
 *
 * Si mostra il campo come sta in un gruppo sul vetro (`LocalFluidCanvasIsGlass` vero: il gruppo lo dà ai suoi figli) e come
 * sta fuori, sulla pagina, nei due temi; si legge la finestra con PixelCopy (come le prove delle R36–R38) e si misurano i
 * pixel veri: il colore dell'incavo e il contrasto del segnaposto contro l'incavo.
 *
 * I grigi del testo secondario sono quelli che danno i rapporti misurati da Mail sui pixel dal vivo (2,88:1 in scuro, 3,42:1 in
 * chiaro): un grigio che sul fondo di serie arriva a 4,5:1 senza che il campo faccia niente non proverebbe il rimedio.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi")
class R39M175FieldOnGlassTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  /** Quello che si misura di un campo: l'incavo dichiarato, la pellicola del vetro, la pagina e i pixel veri. */
  private class Reading(
    val well: Color,
    val film: Color,
    val page: Color,
    val wellPixel: Int,
    val placeholderContrast: Double,
  )

  private fun read(dark: Boolean, onGlass: Boolean): Reading {
    var well = Color.Unspecified
    var film = Color.Unspecified
    var page = Color.Unspecified
    compose.setContent {
      FluidTheme(
        settings = remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false) },
        systemBars = false,
      ) {
        val scheme = MaterialTheme.colorScheme
        // Il testo secondario di Mail: il grigio che sul pozzetto del gruppo fa 2,88:1 in scuro e 3,42:1 in chiaro.
        val secondary = if (dark) Color(0xFFA6A6A9) else Color(0xFF727276)
        MaterialTheme(colorScheme = scheme.copy(onSurfaceVariant = secondary)) {
          CompositionLocalProvider(LocalFluidCanvasIsGlass provides onGlass) {
            film = GlassDefaults.glassFilm()
            page = MaterialTheme.colorScheme.surface
            well = fluidTextFieldWellColor(isError = false)
            Box(
              Modifier.fillMaxSize().background(if (onGlass) film else page),
              contentAlignment = Alignment.TopStart,
            ) {
              Box(Modifier.padding(16.dp)) {
                FluidTextField(value = "", onValueChange = {}, placeholder = "Nome")
              }
            }
          }
        }
      }
    }
    compose.waitForIdle()
    val bitmap = windowBitmap()
    // Il segnaposto e' un nodo di testo del campo: i suoi bordi dicono dove cercare i pixel del testo.
    val text = compose.onAllNodes(hasText("Nome"), useUnmergedTree = true).fetchSemanticsNodes()
      .minBy { it.boundsInRoot.width * it.boundsInRoot.height }.boundsInRoot
    val wellPixel = bitmap.getPixel((text.right + 40f).toInt(), text.center.y.toInt())
    var best = 1.0
    for (y in text.top.toInt() until text.bottom.toInt()) {
      for (x in text.left.toInt() until text.right.toInt()) {
        best = maxOf(best, contrast(bitmap.getPixel(x, y), wellPixel))
      }
    }
    println("R39M175 ${if (dark) "scuro" else "chiaro"} ${if (onGlass) "in gruppo sul vetro" else "fuori dal gruppo"}: " +
      "pozzetto=#%06X pellicola=#%06X contrasto del segnaposto=%.2f:1".format(wellPixel and 0xFFFFFF, film.toArgb() and 0xFFFFFF, best))
    return Reading(well, film, page, wellPixel, best)
  }

  @Test fun inGruppoSulVetroScuro() {
    val r = read(dark = true, onGlass = true)
    assertNear("il pozzetto disegnato e' quello dichiarato", r.well.toArgb(), r.wellPixel)
    assertTrue("in scuro il pozzetto non si schiarisce: e' un incavo, non una piastra piu' chiara della pellicola",
      luminance(r.well) <= luminance(r.film))
    assertTrue("segnaposto a %.2f:1, sotto 4,5:1".format(r.placeholderContrast), r.placeholderContrast >= 4.5)
  }

  @Test fun inGruppoSulVetroChiaro() {
    val r = read(dark = false, onGlass = true)
    assertNear("il pozzetto disegnato e' quello dichiarato", r.well.toArgb(), r.wellPixel)
    assertTrue("in chiaro il pozzetto resta un incavo piu' scuro della pellicola", luminance(r.well) < luminance(r.film))
    assertTrue("segnaposto a %.2f:1, sotto 4,5:1".format(r.placeholderContrast), r.placeholderContrast >= 4.5)
  }

  @Test fun fuoriDalGruppoScuro() {
    val r = read(dark = true, onGlass = false)
    assertNear("il pozzetto fuori dal gruppo e' il velo di onSurface sulla pagina",
      r.well.compositeOver(r.page).toArgb(), r.wellPixel)
    assertTrue("segnaposto a %.2f:1, sotto 4,5:1".format(r.placeholderContrast), r.placeholderContrast >= 4.5)
  }

  @Test fun fuoriDalGruppoChiaro() {
    val r = read(dark = false, onGlass = false)
    assertNear("il pozzetto fuori dal gruppo e' il velo di onSurface sulla pagina",
      r.well.compositeOver(r.page).toArgb(), r.wellPixel)
    assertTrue("segnaposto a %.2f:1, sotto 4,5:1".format(r.placeholderContrast), r.placeholderContrast >= 4.5)
  }

  /** Stesso colore a meno di un livello per canale (l'arrotondamento fra il colore in virgola mobile e il pixel). */
  private fun assertNear(message: String, expected: Int, actual: Int) {
    for (shift in listOf(16, 8, 0)) {
      val d = kotlin.math.abs(((expected shr shift) and 0xFF) - ((actual shr shift) and 0xFF))
      assertTrue("$message: atteso #%06X, letto #%06X".format(expected and 0xFFFFFF, actual and 0xFFFFFF), d <= 1)
    }
  }

  // --- Misure ----------------------------------------------------------------------------------------------------

  private fun luminance(c: Color): Double = luminance(c.toArgb())

  private fun luminance(argb: Int): Double {
    fun lin(v: Int): Double = (v / 255.0).let { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
    return 0.2126 * lin((argb shr 16) and 0xFF) + 0.7152 * lin((argb shr 8) and 0xFF) + 0.0722 * lin(argb and 0xFF)
  }

  private fun contrast(a: Int, b: Int): Double {
    val la = luminance(a)
    val lb = luminance(b)
    return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
  }

  /** La finestra letta con PixelCopy, come nelle prove delle R36–R38. */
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

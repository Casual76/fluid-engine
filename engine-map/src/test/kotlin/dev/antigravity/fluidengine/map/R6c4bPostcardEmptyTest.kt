package dev.antigravity.fluidengine.map

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R6 · C4b · Quando una fotografia della mappa è «senza tessere» ([fluidPostcardLooksEmpty]): tutta del colore di fondo
 * dello stile, quello che MapLibre disegna quando le tessere non arrivano. Una cartolina di mare aperto (un colore solo,
 * ma non quello di fondo) e una cartolina con le strade valgono.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R6c4bPostcardEmptyTest {
  private val explore = FluidMapStyles.Explore

  private fun filled(colour: Color, w: Int = 320, h: Int = 180) =
    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(colour.toArgb()) }

  @Test fun ilSoloFondoDelloStileESenzaTessere() {
    assertTrue(fluidPostcardLooksEmpty(filled(explore.swatch).asImageBitmap(), explore.swatch))
    assertTrue("in scuro", fluidPostcardLooksEmpty(filled(explore.darkSwatch).asImageBitmap(), explore.darkSwatch))
  }

  @Test fun ilMareApertoVale() {
    assertFalse(fluidPostcardLooksEmpty(filled(Color(0xFFAAD3DF)).asImageBitmap(), explore.swatch))
  }

  @Test fun unaStradaBastaPerValere() {
    val bitmap = filled(explore.swatch)
    // Una strada bianca larga 12 px, in diagonale: tocca la griglia dei punti guardati.
    for (x in 0 until bitmap.width) for (d in 0 until 12) {
      val y = (x * bitmap.height / bitmap.width + d).coerceIn(0, bitmap.height - 1)
      bitmap.setPixel(x, y, Color.White.toArgb())
    }
    assertFalse(fluidPostcardLooksEmpty(bitmap.asImageBitmap(), explore.swatch))
  }
}

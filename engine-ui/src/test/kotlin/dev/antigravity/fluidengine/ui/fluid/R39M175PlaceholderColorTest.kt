package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39 · M-175 (Pampa Mail) · «Il campo di testo dentro un gruppo sul vetro: il segnaposto sta a 2,88:1 in scuro e 3,42:1 in chiaro.»
 *
 * Sola aritmetica di colori, senza finestra: [fluidTextFieldPlaceholderColor] porta il segnaposto a **4,5:1** contro il suo
 * pozzo (letto composto sulla pagina) e lascia com'è un colore che ci arriva già. La prova col campo disegnato davvero, coi
 * pixel, è `R39M175FieldOnGlassTest` nel modulo `sample`.
 */
class R39M175PlaceholderColorTest {

  /** Il grigio secondario di Pampa Mail in scuro e in chiaro: i due casi della segnalazione. */
  private val darkSecondary = Color(0xFFA6A6A9)
  private val lightSecondary = Color(0xFF727276)

  private fun ratio(a: Color, b: Color) = fluidContrastRatio(a, b)

  @Test
  fun `in scuro il segnaposto grigio sul pozzo scurito arriva a 4,5 a 1`() {
    val ground = Color(0xFF111114)
    val well = lerp(Color(0xFF3A3A3F), Color.Black, FluidTextFieldDarkRecess)
    val color = fluidTextFieldPlaceholderColor(darkSecondary, well, ground, Color(0xFFEDEDEF))
    assertTrue("contrasto ${ratio(color, well.compositeOver(ground))}", ratio(color, well.compositeOver(ground)) >= 4.5f)
  }

  @Test
  fun `in chiaro il segnaposto grigio sul pozzo arriva a 4,5 a 1`() {
    val ground = Color(0xFFF4F4F6)
    val well = lerp(Color(0xFFF0F0F2), Color(0xFF1B1B1F), 0.18f)
    // Era 3,42:1 (la segnalazione): lo stato di partenza, per non provare un caso che gia' passava.
    assertTrue("partenza ${ratio(lightSecondary, well)}", ratio(lightSecondary, well) < 4.5f)
    val color = fluidTextFieldPlaceholderColor(lightSecondary, well, ground, Color(0xFF1B1B1F))
    assertTrue("contrasto ${ratio(color, well.compositeOver(ground))}", ratio(color, well.compositeOver(ground)) >= 4.5f)
  }

  @Test
  fun `un segnaposto che ci arriva gia' non cambia`() {
    val ground = Color(0xFF111114)
    val well = Color.Black
    val color = fluidTextFieldPlaceholderColor(darkSecondary, well, ground, Color.White)
    assertEquals("e' gia' sopra la soglia: lo stesso colore", darkSecondary, color)
  }

  @Test
  fun `su ogni grigio il segnaposto arriva a 4,5 a 1 con ogni testo secondario`() {
    val seconds = listOf(darkSecondary, lightSecondary, Color(0xFF8C8C90), Color(0xFF777777), Color(0xFFFFFFFF), Color(0xFF000000))
    val onSurfaces = listOf(Color.White, Color.Black, Color(0xFFEDEDEF), Color(0xFF1B1B1F))
    for (g in 0..255 step 5) {
      val ground = Color(g / 255f, g / 255f, g / 255f)
      for (w in 0..255 step 5) {
        val well = Color(w / 255f, w / 255f, w / 255f)
        for (base in seconds) for (on in onSurfaces) {
          val color = fluidTextFieldPlaceholderColor(base, well, ground, on)
          val r = ratio(color, well.compositeOver(ground))
          assertTrue("base=$base pozzo=$w pagina=$g -> $r", r >= 4.5f)
        }
      }
    }
  }

  @Test
  fun `un pozzo velato si legge composto sulla pagina`() {
    // Il pozzo di un campo fuori dal gruppo e' `onSurface` al 12%: sulla pagina scura lo schiarisce appena.
    val ground = Color(0xFF111114)
    val veil = Color.White.copy(alpha = 0.12f)
    val color = fluidTextFieldPlaceholderColor(Color(0xFF55555A), veil, ground, Color(0xFFEDEDEF))
    assertTrue(ratio(color, veil.compositeOver(ground)) >= 4.5f)
  }

  @Test
  fun `il ritocco e' il minimo che serve e resta fra il colore e la meta`() {
    val ground = Color(0xFF111114)
    val well = Color(0xFF3A3A3F)
    val base = Color(0xFF6A6A70)
    val color = fluidTextFieldPlaceholderColor(base, well, ground, Color(0xFFEDEDEF))
    assertTrue(ratio(base, well.compositeOver(ground)) < 4.5f)
    // Piu' vicino al grigio di partenza che al testo pieno: non diventa il testo primario.
    assertTrue("luminanza ${color.red}", color.red < Color(0xFFEDEDEF).red)
    assertTrue("non piu' scuro del partenza", color.red >= base.red)
  }

  @Test
  fun `il pozzo scuro in un gruppo non e' piu' chiaro della pellicola`() {
    // R39 · M-175: in scuro il pozzo e' un incavo (la pellicola verso il nero), non una piastra piu' chiara.
    val film = Color(0xFF2A2A2E)
    val well = lerp(film, Color.Black, FluidTextFieldDarkRecess)
    assertTrue("pozzo ${well.red} pellicola ${film.red}", well.red < film.red && well.green < film.green && well.blue < film.blue)
  }
}

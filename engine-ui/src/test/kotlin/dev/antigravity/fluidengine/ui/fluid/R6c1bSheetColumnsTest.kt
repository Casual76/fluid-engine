package dev.antigravity.fluidengine.ui.fluid

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.roundToInt

/**
 * R6-C1b · Le colonne delle miniature del PDF mentre il foglio sale (dal Tab S9 in formato telefono, R13: 2 colonne a metà
 * foglio, 3 in cima). Il foglio a un detent parziale rientra di [FluidSheetFloatingInset] per lato e si allarga a filo
 * mentre sale ([fluidSheetInsetPx]); il contenuto riceve la larghezza di adesso e [FluidSheetWidthSlack] quello che manca
 * a quella di cima. Qui ogni passo della salita, da rientro pieno a filo, con le misure della griglia delle miniature
 * (celle da almeno 112 dp, 17 dp di margine e fra le celle). Densità 3.
 */
class R6c1bSheetColumnsTest {
  private val d = 3f
  private val cell = (112 * d).roundToInt()
  private val gap = (17 * d).roundToInt()

  /** Le colonne a «grandezza» [largeness] in una finestra larga [windowDp], con il conto nuovo o, senza [steady], come `Adaptive`. */
  private fun columns(windowDp: Float, largeness: Float, steady: Boolean): Int {
    val window = windowDp * d
    val inset = fluidSheetInsetPx(largeness, d)
    val width = (window - 2f * inset).roundToInt()
    val slack = FluidSheetWidthSlack().apply { px = (window.roundToInt() - width).coerceAtLeast(0) }
    val available = width - 2 * gap
    return fluidSheetSteadyColumns(available, gap, cell, if (steady) slack else null)
  }

  private val climb = (0..50).map { it / 50f }

  @Test fun `a 411 dp le miniature hanno 3 colonne a ogni altezza del foglio`() {
    val seen = climb.map { columns(411f, it, steady = true) }
    assertEquals("sempre 3 colonne mentre il foglio sale: $seen", setOf(3), seen.toSet())
  }

  @Test fun `col conto di prima (Adaptive) a 411 dp le colonne saltavano da 2 a 3`() {
    val seen = climb.map { columns(411f, it, steady = false) }
    assertEquals("a metà, rientrato", 2, seen.first())
    assertEquals("in cima, a filo", 3, seen.last())
  }

  @Test fun `su altre larghezze il numero di colonne non cambia mai con l'altezza`() {
    for (window in listOf(320f, 360f, 375f, 393f, 400f, 411f, 412f, 430f, 480f, 600f)) {
      val seen = climb.map { columns(window, it, steady = true) }.toSet()
      assertEquals("a $window dp: $seen", 1, seen.size)
    }
  }
}

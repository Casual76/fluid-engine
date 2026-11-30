package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M6b · Le voci alla posa quando il pannello delle voci e' posato all'intero e la goccia no (il layer dei menu,
 * `panelInLayout`): fino alla posa le voci seguivano il ritaglio della goccia, che si posa sul pannello vero, e alla posa
 * tornavano al pannello all'intero in un fotogramma. Nel layer vero, sulla base, il salto era di 0,34–0,57 px
 * (`TempiDeiMenuLayerTest`); qui la mappa misura lo scarto dalla posa della goccia ([fluidMenuLensMap], `rest`).
 *
 * Solo verde: il parametro `rest` e' nuovo, sulla base la prova non si compila. Il rosso e' `TempiDeiMenuLayerTest`.
 */
class MenuFinePannelloInteroTest {

  /** La posa della goccia (il pannello vero) e il pannello delle voci, posato all'intero piu' vicino. */
  private val rest = Rect(120.4f, 400.45f, 640.4f, 820.45f)
  private val panel = Rect(120f, 400f, 640f, 820f)

  private fun clip(off: Float) = Rect(rest.left + off, rest.top + off * 0.5f, rest.right - off * 0.7f, rest.bottom - off)

  /** Dove si vede la voce in basso a destra del pannello con la mappa [map]. */
  private fun seen(map: FluidMenuContentMap): Offset {
    val p = Offset(panel.right - 24f, panel.bottom - 30f)
    return panel.center + (p - panel.center) * map.scale + map.translation
  }

  @Test
  fun theItemsDoNotJumpWhenTheDropSettlesOnAPanelOffTheWholePixel() {
    val offs = listOf(3f, 2f, 1.4f, 1f, 0.7f, 0.5f, 0.35f, 0.24f, 0.1f, 0f)
    val positions = offs.map { seen(fluidMenuLensMap(panel, clip(it), rest = rest)) } + seen(FluidMenuContentMap.Identity)
    val steps = positions.zipWithNext { a, b -> (b - a).getDistance() }
    println("M6B passi della voce col pannello all'intero (px): ${steps.map { "%.3f".format(it) }}")
    assertTrue("salto alla posa: ${steps.last()} px", steps.last() <= 0.01f)
    for (i in 1 until steps.size) assertTrue("passo $i: ${steps[i]}", steps[i] <= steps[0] + 0.01f)
    // A vetro posato (il ritaglio sparito, le voci nel pannello) la mappa e' l'identita'.
    assertEquals(FluidMenuContentMap.Identity, fluidMenuLensMap(panel, panel, rest = rest))
  }

  @Test
  fun withoutTheRestOfTheDropTheItemsWouldJumpByTheFractionOfAPixel() {
    // Lo stesso, misurando lo scarto dal pannello all'intero: a ritaglio posato le voci restano spostate di una parte dei
    // 0,6 px fra le due pose fino all'ultimo fotogramma (sulla base, senza lo sfumare, di tutti).
    val atRest = seen(fluidMenuLensMap(panel, clip(0f)))
    val jump = (seen(FluidMenuContentMap.Identity) - atRest).getDistance()
    println("M6B senza la posa della goccia: salto di %.3f px".format(jump))
    assertTrue("salto $jump", jump > 0.05f)
  }
}

package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R5 C9b · Il controllo segmentato a capsula, come iOS 26 (scelta di Alessio del 29/11): la pista e la goccia sono
 * capsule **concentriche**. Prima erano rettangoli con gli angoli da 9 e 7 dp.
 *
 * Guardia sul valore (sulla base queste costanti non c'erano: le forme erano scritte dentro il composable). La prova nei
 * pixel, rossa sulla base, e' `C9bSegmentatoCapsulaTest` nella galleria.
 */
class FluidSegmentedShapeC9bTest {
  private val density = Density(2.625f)

  private fun radius(shape: androidx.compose.ui.graphics.Shape, wDp: Float, hDp: Float): Float {
    val outline = shape.fluidClipShape.createOutline(Size(wDp * density.density, hDp * density.density), LayoutDirection.Ltr, density)
    assertTrue("il ritaglio e' un rettangolo arrotondato, sulla GPU", outline is Outline.Rounded)
    return (outline as Outline.Rounded).roundRect.topLeftCornerRadius.x
  }

  @Test
  fun `pista e goccia sono capsule`() {
    assertEquals(FluidCapsuleShape, SegmentTrackShape)
    assertEquals(FluidCapsuleShape, SegmentDropShape)
  }

  @Test
  fun `la goccia e' concentrica alla pista`() {
    val trackH = SegmentHeight.value
    val dropH = trackH - SegmentPillInset.value * 2f
    // Un segmentato a tutta riga di un telefono (343 dp) con tre voci: la goccia e' larga un terzo meno i margini.
    val track = radius(SegmentTrackShape, 343f, trackH)
    val drop = radius(SegmentDropShape, (343f - SegmentPillInset.value * 2f) / 3f, dropH)
    assertEquals("raggio della pista: meta' dell'altezza", trackH / 2f * density.density, track, 0.5f)
    assertEquals("raggio della goccia: quello della pista meno il margine", track - SegmentPillInset.value * density.density, drop, 0.5f)
    // Sotto il dito la goccia cresce di 78/56 e resta una capsula.
    val pressed = radius(SegmentDropShape, (343f - 4f) / 3f * 78f / 56f, dropH * 78f / 56f)
    assertEquals(dropH * 78f / 56f / 2f * density.density, pressed, 0.5f)
  }
}

package dev.antigravity.fluidengine.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * R4, Muse W4 7: la ricetta dell'editor accettava numeri impossibili (`NaN`, infiniti, misure zero o negative), che poi
 * facevano cadere il salvataggio o l'anteprima.
 */
class FluidEditorNumbersR4RitTest {

  @Test fun unaRegolazioneNonNumeroValeComeQuellaNeutra() {
    assertEquals(0f, FluidAdjustment.Exposure.clamp(Float.NaN))
    val edit = FluidImageEdit.Original.with(FluidAdjustment.Warmth, 20f).with(FluidAdjustment.Warmth, Float.NaN)
    assertEquals(0f, edit.adjustments[FluidAdjustment.Warmth])
    // Gli infiniti restano ai bordi del righello, come ogni valore fuori misura.
    assertEquals(100f, FluidAdjustment.Exposure.clamp(Float.POSITIVE_INFINITY))
    assertEquals(0f, FluidAdjustment.Sharpness.clamp(Float.NEGATIVE_INFINITY))
    // Una ricetta salvata con un NaN si riapre.
    val read = FluidImageEdit.decode("fluid-edit/1;q=0;adj=exposure:NaN,contrast:10")!!
    assertEquals(0f, read.adjustments[FluidAdjustment.Exposure])
    assertEquals(10f, read.adjustments[FluidAdjustment.Contrast])
  }

  private fun refused(name: String, make: () -> FluidCropGeometry) {
    try {
      val made = make()
      fail("$name accettato: $made")
    } catch (e: IllegalArgumentException) {
      assertTrue("il messaggio non dice quale numero: ${e.message}", e.message!!.contains(name))
    }
  }

  @Test fun laGeometriaRifiutaINumeriImpossibiliEDiceQuale() {
    refused("angle") { FluidCropGeometry(angle = Float.NaN) }
    refused("angle") { FluidCropGeometry(angle = Float.POSITIVE_INFINITY) }
    refused("centerX") { FluidCropGeometry(centerX = Float.NaN) }
    refused("centerY") { FluidCropGeometry(centerY = Float.NEGATIVE_INFINITY) }
    refused("width") { FluidCropGeometry(width = Float.NaN) }
    refused("width") { FluidCropGeometry(width = 0f) }
    refused("width") { FluidCropGeometry(width = Float.POSITIVE_INFINITY) }
    refused("height") { FluidCropGeometry(height = -0.5f) }
    // Una ricetta salvata con un numero impossibile non e' una ricetta.
    assertNull(FluidImageEdit.decode("fluid-edit/1;c=0.5,0.5,NaN,1"))
  }

  @Test fun unRitaglioColCentroSulBordoSiRaddrizzaSenzaCadere() {
    // Il centro sul bordo (una ricetta lo permette): `fitted` lo stringe fino quasi a niente, e il file esce di un pixel.
    for (g in listOf(
      FluidCropGeometry(angle = 10f, centerX = 0f),
      FluidCropGeometry(angle = -10f, centerY = 1f),
      FluidImageEdit.decode("fluid-edit/1;a=5;c=1,0,0.5,0.5")!!.geometry,
    )) {
      val fitted = g.fitted(4000, 3000)
      assertTrue("$fitted", fitted.width > 0f && fitted.height > 0f)
      assertEquals(1 to 1, fitted.outputSize(4000, 3000))
    }
  }
}

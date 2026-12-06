package dev.antigravity.fluidengine.ui.fluid.composer

import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidComposerTray
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * F8.34 · Gli allegati del vassoio, puri: il raggio concentrico al campo e la larghezza di una foto nelle sue proporzioni.
 * Sui pixel: `F8p34ComposerFieldPixelsTest` e `F8p34ComposerScenesTest` (sample).
 */
class F8p34ComposerAttachmentGeometryTest {
  @Test fun theTileIsConcentricToTheField() {
    // Il raggio del campo (26 dp) meno la distanza dal bordo (16 dp, sopra e ai lati): 10 dp.
    assertEquals(FluidComposerTray.FieldRadius - 16.dp, FluidComposerAttachmentDefaults.Radius)
    assertEquals(10f, FluidComposerAttachmentDefaults.Radius.value, 0f)
  }

  @Test fun aPhotoKeepsItsProportionsBetweenThreeQuartersAndTwo() {
    assertEquals(64f, fluidComposerPhotoWidth(null).value, 0f)
    assertEquals(64f, fluidComposerPhotoWidth(1f).value, 1e-4f)
    // La foto del razzo, 640 × 427: 96 dp.
    assertEquals(64f * 640f / 427f, fluidComposerPhotoWidth(640f / 427f).value, 1e-3f)
    assertEquals(48f, fluidComposerPhotoWidth(0.5f).value, 1e-4f)
    assertEquals(128f, fluidComposerPhotoWidth(3f).value, 1e-4f)
    // Un numero che non è una proporzione: il quadrato di prima.
    assertEquals(64f, fluidComposerPhotoWidth(Float.NaN).value, 0f)
    assertEquals(64f, fluidComposerPhotoWidth(0f).value, 0f)
    assertEquals(64f, fluidComposerPhotoWidth(Float.POSITIVE_INFINITY).value, 0f)
  }
}

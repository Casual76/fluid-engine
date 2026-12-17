package dev.antigravity.fluidengine.sample

import dev.antigravity.fluidengine.sample.viewer.galleryJpeg
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class R39SampleJpegTest {
  @Test fun diagnosticaELuoghiLeggonoIlJpegDellaGalleria() {
    galleryJpeg(RuntimeEnvironment.getApplication()).use { input ->
      assertEquals(0xff, input.read())
      assertEquals(0xd8, input.read())
    }
  }
}

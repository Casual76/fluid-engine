package dev.antigravity.fluidengine.viewer.data

import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileInfo
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class F8p141ViewerSubtitleTest {
  @Test fun `il sottotitolo wavefront usa le unita delle liste`() {
    for (locale in listOf(Locale.ITALY, Locale.US)) {
      val info = fluidDataViewerInfo(
        FluidFileInfo("cubo.obj", "model/obj", 403L), emptyList(), "Wavefront OBJ",
        settings = FluidDataSettings(locale = locale),
      )
      assertEquals("Wavefront OBJ · 403\u00A0B", info.subtitle)
    }
  }
}

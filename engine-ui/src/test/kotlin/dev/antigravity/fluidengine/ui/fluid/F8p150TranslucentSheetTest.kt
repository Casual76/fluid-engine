package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density
import dev.antigravity.fluidengine.ui.glass.backdrop.Backdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.backdrops.combinedBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.backdrops.emptyBackdrop
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class F8p150TranslucentSheetTest {
  private val scrim = source(ready = true)

  @Test fun theScrimAloneDoesNotCountAsAPage() {
    assertFalse(fluidSheetBackdropHasPage(combinedBackdrop(emptyBackdrop(), scrim)))
  }

  @Test fun anUnavailablePageDoesNotCountAsAPage() {
    assertFalse(fluidSheetBackdropHasPage(combinedBackdrop(source(ready = false), scrim)))
  }

  @Test fun aReadyPageBelowTheScrimKeepsTheGlass() {
    assertTrue(fluidSheetBackdropHasPage(combinedBackdrop(source(ready = true), scrim)))
  }

  @Test fun anotherPageLayerCanSupplyTheCapture() {
    val page = combinedBackdrop(emptyBackdrop(), source(ready = true))
    assertTrue(fluidSheetBackdropHasPage(combinedBackdrop(page, scrim)))
  }

  private fun source(ready: Boolean) = object : Backdrop {
    override val isCoordinatesDependent = false
    override fun isReadyToSample() = ready
    override fun DrawScope.drawBackdrop(
      density: Density,
      coordinates: LayoutCoordinates?,
      layerBlock: (GraphicsLayerScope.() -> Unit)?,
    ) = Unit
  }
}

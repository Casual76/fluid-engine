package dev.antigravity.fluidengine.sample.novita

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasTestTag
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassSize
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R10-A2 · Una scala sola (scelta di Alessio del 29/11, «A»): un [FluidButton] senza `size` prende la taglia d'ambiente
 * dei tasti ([LocalFluidGlassSize]), come `controlSize` di SwiftUI vale anche per i tasti pieni. Compact → piccolo, Regular
 * → medio, Large → grande; dalla R6 C4b (scelta di Alessio del 30/11) alti quanto il vetro della stessa taglia: 40, 48 e
 * 54 dp (prima 32, 42 e 50). Una taglia scritta vince; fogli e popover tornano alla taglia di serie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class R10a2TaglieTest : F8p28SegmentBase() {

  private fun height(tag: String): Float =
    compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().first().size.height / px

  @Test fun unTastoPienoSenzaTagliaPrendeQuellaDAmbiente() {
    mountPage(dark = false) {
      Column {
        for (size in FluidGlassSize.entries) {
          CompositionLocalProvider(LocalFluidGlassSize provides size) {
            FluidButton(text = "Principale", onClick = {}, modifier = Modifier.testTag("pieno-${size.name}"))
            FluidButton(text = "Tinta", onClick = {}, style = FluidButtonStyle.Tinted, modifier = Modifier.testTag("tinta-${size.name}"))
          }
        }
      }
    }
    assertEquals("Compact", 40f, height("pieno-Compact"), 0.5f)
    assertEquals("Regular", 48f, height("pieno-Regular"), 0.5f)
    assertEquals("Large", 54f, height("pieno-Large"), 0.5f)
    assertEquals("Tinta Compact", 40f, height("tinta-Compact"), 0.5f)
    assertEquals("Tinta Large", 54f, height("tinta-Large"), 0.5f)
  }

  @Test fun unaTagliaScrittaVinceSuQuellaDAmbiente() {
    mountPage(dark = false) {
      CompositionLocalProvider(LocalFluidGlassSize provides FluidGlassSize.Large) {
        FluidButton(text = "Piccolo", onClick = {}, size = FluidButtonSize.Small, modifier = Modifier.testTag("scritto"))
      }
    }
    assertEquals(40f, height("scritto"), 0.5f)
  }

  /** Un foglio aperto da una zona Large torna alla taglia di serie (iOS 27: un foglio non eredita), anche per i pieni. */
  @Test fun inUnFoglioIlTastoPienoTornaMedio() {
    mountPage(dark = false) {
      CompositionLocalProvider(LocalFluidGlassSize provides FluidGlassSize.Large) {
        FluidButton(text = "Fuori", onClick = {}, modifier = Modifier.testTag("fuori"))
        FluidGlassSheet(visible = true, onDismissRequest = {}, paneTitle = "Foglio") {
          FluidButton(text = "Dentro", onClick = {}, modifier = Modifier.testTag("dentro"))
        }
      }
    }
    advance(1_200)
    assertEquals("fuori dal foglio, Large", 54f, height("fuori"), 0.5f)
    assertEquals("dentro il foglio, di serie", 48f, height("dentro"), 0.5f)
  }
}

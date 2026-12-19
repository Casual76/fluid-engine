package dev.antigravity.fluidengine.sample

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileInfoSheet
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * AD-1 · Il pannello delle informazioni di un file mescola già da sé vetro e pagina. Se anche il vetro passasse al lato
 * della pagina, salendo sopra una foto nera il titolo sparirebbe a metà strada (1,2:1): qui si legge in ogni fotogramma.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R39AD1ViewerInfoInkTest : R39TabletGlass() {
  override val width get() = 873
  override val height get() = 1893

  private val texts = listOf("Scogliera al tramonto", "Foto JPEG", "Primo fatto", "Secondo fatto")
  private var open by mutableStateOf(false)

  @Test @Config(qualifiers = "it-rIT-w411dp-h891dp-port-340dpi") fun telefono() {
    val info = FluidViewerInfo(FluidFileInfo("scogliera.jpg"), title = texts[0], subtitle = texts[1], facts = texts.drop(2))
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false)) {
        val host = rememberFluidGlassModalHostState()
        val backdrop = rememberGlassBackdrop()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host, LocalGlassBackdrop provides backdrop) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).drawBehind {
              drawRect(Color.Black)
              drawRect(Color(0xFF909090), Offset(0f, size.height * .1f), Size(size.width, size.height * .25f))
            })
            FluidFileInfoSheet(if (open) info else null, { open = false })
            FluidGlassModalHost(host, backdrop)
          }
        }
      }
    }
    frames(8)
    compose.runOnUiThread { open = true }
    settle()

    val pane = SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)
    val failures = mutableListOf<String>()
    fun check(tag: String) {
      val image = shot("ad1-info-$tag")
      val ratios = texts.map { text ->
        val box = compose.onNode(hasText(text) and hasAnyAncestor(pane), useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
        R39GlassLegibilityBench.markContrast(image, box)
      }
      image.recycle()
      val line = "AD-1 info $tag " + ratios.joinToString { "%.2f".format(it) }
      println(line)
      if (ratios.any { it < 4.5f }) failures += line
    }
    fun tapHandle() {
      val sheet = compose.onNode(pane, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
      compose.onRoot().performTouchInput { click(Offset(sheet.center.x, sheet.top + 20f)) }
    }
    check("mezzo")
    tapHandle()
    for (frame in 2..48 step 2) {
      frames(2)
      check("su-%02d".format(frame))
    }
    settle()
    check("alto")
    tapHandle()
    settle()
    check("ritorno")
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }
}

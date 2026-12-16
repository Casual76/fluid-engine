package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.graphics.Color as Pixel
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationOptions
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationSidebar
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.LocalFluidChromeController
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Star
import dev.antigravity.fluidengine.ui.fluid.rememberFluidChromeController
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Archive, E-177. La pagina e la barra laterale viste dal foglio alla radice. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R39E177NavigationSheetGlassTest : R39TabletGlass() {
  @Test @Config(qualifiers = PortraitS9) fun rail() = measure(sections = false)
  @Test @Config(qualifiers = LandscapeS9) fun laterale() = measure(sections = true)

  private var theme by mutableStateOf(ThemeMode.LIGHT)
  private var show by mutableStateOf(false)
  private var detents by mutableStateOf(false)
  private var page = Rect.Zero

  private fun measure(sections: Boolean) {
    val items = listOf("Recenti", "Archivio", "File").map { FluidTabItem(it, it, FluidIcons.Star) }
    val options = if (!sections) FluidAdaptiveNavigationOptions() else FluidAdaptiveNavigationOptions(
      sidebar = FluidNavigationSidebar(
        listOf(FluidSidebarGroup(null, listOf(FluidSidebarItem("foto", "Fotografie", FluidIcons.Star)))),
        "foto", {},
      ),
    )
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = theme, dynamicColorEnabled = false)) {
        val chrome = rememberFluidChromeController()
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidChromeController provides chrome, LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            FluidAdaptiveNavigation(items, "Recenti", {}, options) {
              Box(Modifier.fillMaxSize().onGloballyPositioned { page = it.boundsInWindow() }.drawBehind {
                drawRect(Color(0xFF209CCA))
                for (x in 0 until size.width.toInt() step 16) {
                  drawRect(Color.White, Offset(x.toFloat(), 0f), Size(8f, 600f))
                }
              })
              FluidGlassModalPortal(
                visible = show && !detents, onDismissRequest = {},
                presentation = FluidGlassModalPresentation.Sheet, paneTitle = "Foglio",
              ) { Box(Modifier.fillMaxWidth().height(260.dp)) }
              FluidGlassSheet(
                visible = show && detents, onDismissRequest = {}, paneTitle = "Foglio",
                detents = setOf(FluidSheetDetent.Height(290.dp)),
              ) { Box(Modifier.fillMaxSize()) }
            }
            FluidGlassModalHost(host, chrome.activeBackdrop.value)
          }
        }
      }
    }
    val failures = mutableListOf<String>()
    for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
      compose.runOnUiThread { theme = mode }
      settle()
      val nav = Rect(42f, 80f, page.left - 42, 580f)
      val body = Rect(page.left + 50, 80f, page.left + 280, 580f)
      val bare = shot("pagina-$mode")
      val base = R39GlassLegibilityBench.detail(bare, nav, 4)
      val stripes = R39GlassLegibilityBench.detail(bare, body, 4)
      bare.recycle()
      assertTrue("mancano i segni prima del foglio: $nav $base $stripes", base > 0.01f && stripes > 0.01f)
      for (fixed in listOf(false, true)) {
        compose.runOnUiThread { detents = fixed; show = true }
        settle()
        val tag = "barra-$mode-$fixed"
        val image = shot(tag)
        val sheet = R39MG24MorphMenuBench.allNodes(compose).single {
          it.config.getOrNull(SemanticsProperties.PaneTitle) == "Foglio"
        }.boundsInWindow
        val ratio = R39GlassLegibilityBench.detail(image, nav, 4) / base
        val bodyRatio = R39GlassLegibilityBench.detail(image, body, 4) / stripes
        val step = jump(image, sheet)
        image.recycle()
        checkRest(failures)
        val line = "$tag $sheet colonna=${page.left} dettagli barra=$ratio pagina=$bodyRatio salto=$step"
        println(line)
        if (ratio < 0.003f || abs(ratio - bodyRatio) > 0.2f) failures += "barra: $line"
        if (step > 8) failures += "bordo: $line"
        compose.runOnUiThread { show = false }
        settle()
      }
    }
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }

  // Delta massimo fra pixel adiacenti, orizzontale e verticale, attorno ai 150 px segnalati.
  // Restiamo dentro il vetro, senza il riflesso del bordo curvo e senza la maniglia.
  private fun jump(image: Bitmap, sheet: Rect): Int {
    fun delta(a: Int, b: Int) = maxOf(
      abs(Pixel.red(a) - Pixel.red(b)), abs(Pixel.green(a) - Pixel.green(b)), abs(Pixel.blue(a) - Pixel.blue(b)),
    )
    var max = 0
    val left = sheet.left.roundToInt()
    val bottom = sheet.bottom.roundToInt()
    for (y in bottom - 245..bottom - 52) {
      // La colonna termina 25 px dentro il foglio in orizzontale, 97 px in verticale.
      val start = left + if (y < bottom - 90) 16 else 35
      for (x in start..left + 260) {
        val c = image.getPixel(x, y)
        max = maxOf(max, delta(c, image.getPixel(x + 1, y)), delta(c, image.getPixel(x, y + 1)))
      }
    }
    return max
  }
}

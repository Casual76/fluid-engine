package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.onNodeWithText
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.fluid.FluidSheetScaffold
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * AD-1 (Archive, E-179) · A tutta altezza il foglio è una pagina piena del colore del tema: titolo, messaggio, righe e
 * tasti di vetro si leggono su quella, qualunque foto ci sia sotto il vetro che non si vede più.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R39AD1LargeSheetInkTest : R39TabletGlass() {
  private enum class Photo { Wide, Tall, White, Black }

  override val width get() = if (phone) 873 else super.width
  override val height get() = if (phone) 1893 else super.height
  private val phone get() = compose.activity.resources.configuration.screenWidthDp < 500

  private val texts = listOf("Salva una copia", "Destinazione: Documenti", "Cartella", "Sul dispositivo", "Salva qui")
  private val failures = mutableListOf<String>()
  /** Le luminanze dell'inchiostro con cui il contenuto del foglio si è composto, dall'apertura. */
  private val inks = mutableListOf<Float>()
  private var photo by mutableStateOf(Photo.Wide)
  private var theme by mutableStateOf(ThemeMode.LIGHT)
  private var open by mutableStateOf(false)
  private var detent by mutableStateOf<FluidSheetDetent>(FluidSheetDetent.Large)

  private fun DrawScope.picture() {
    drawRect(if (photo == Photo.White) Color.White else Color.Black)
    val shade = Color(0xFF909090)
    when (photo) {
      Photo.Wide -> drawRect(shade, Offset(0f, size.height * .3f), Size(size.width, size.height * .4f))
      Photo.Tall -> drawRect(Color.White, Offset(0f, size.height * .05f), Size(size.width, size.height * .9f))
      else -> Unit
    }
  }

  private fun scene() = compose.setContent {
    FluidTheme(EngineSettings(themeMode = theme, dynamicColorEnabled = false)) {
      val host = rememberFluidGlassModalHostState()
      val backdrop = rememberGlassBackdrop()
      CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
        Box(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).drawBehind { picture() })
          FluidGlassSheet(
            open, { open = false }, detents = setOf(FluidSheetDetent.Medium, FluidSheetDetent.Large), selectedDetent = detent,
            onSelectedDetentChange = { detent = it },
          ) {
            val ink = MaterialTheme.colorScheme.onSurface.luminance()
            SideEffect { inks += ink }
            FluidSheetScaffold(title = texts[0], message = texts[1]) {
              FluidListGroup { FluidListRow(texts[2], subtitle = texts[3]) }
              FluidGlassButton(onClick = {}, text = texts[4])
            }
          }
          FluidGlassModalHost(host, backdrop)
        }
      }
    }
  }

  private fun check(image: Bitmap, tag: String) {
    val ratios = texts.map { text ->
      val box = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
      R39GlassLegibilityBench.markContrast(image, box)
    }
    val line = "AD-1 $tag-$width " + ratios.joinToString { "%.2f".format(it) }
    println(line)
    if (ratios.any { it < 4.5f }) failures += line
  }

  private fun measure(light: List<Photo>, dark: List<Photo> = emptyList()) {
    scene()
    frames(8)
    val cases = light.map { ThemeMode.LIGHT to it } + dark.flatMap { listOf(ThemeMode.DARK to it, ThemeMode.AMOLED to it) }
    for ((mode, frame) in cases) {
      inks.clear()
      compose.runOnUiThread { theme = mode; photo = frame; detent = FluidSheetDetent.Large; open = true }
      // Appena arrivato: il testo nasce già del colore giusto, non lo prende dopo.
      frames(45)
      val arriving = shot("ad1-$mode-$frame-arrivo")
      check(arriving, "$mode $frame arrivo")
      arriving.recycle()
      settle()
      val large = shot("ad1-$mode-$frame-alto")
      check(large, "$mode $frame alto")
      if (inks.any { (it > .5f) == (mode == ThemeMode.LIGHT) }) failures += "$mode $frame: all'apertura il testo cambia colore $inks"
      large.recycle()
      // Giù al vetro e di nuovo su: il testo segue ogni volta quello che ha sotto.
      compose.runOnUiThread { detent = FluidSheetDetent.Medium }
      settle()
      val medium = shot("ad1-$mode-$frame-mezzo")
      if (frame == Photo.White || frame == Photo.Black) check(medium, "$mode $frame mezzo")
      medium.recycle()
      compose.runOnUiThread { detent = FluidSheetDetent.Large }
      settle()
      val again = shot("ad1-$mode-$frame-ritorno")
      check(again, "$mode $frame ritorno")
      again.recycle()
      checkRest(failures)
      compose.runOnUiThread { open = false }
      settle()
    }
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }

  @Test @Config(qualifiers = PortraitS9) fun tabletVerticale() = measure(Photo.entries, listOf(Photo.Wide))
  @Test @Config(qualifiers = LandscapeS9) fun tabletOrizzontale() = measure(listOf(Photo.Wide))
  @Test @Config(qualifiers = "it-rIT-w411dp-h891dp-port-340dpi") fun telefono() = measure(listOf(Photo.Wide))
}

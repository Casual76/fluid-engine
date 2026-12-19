package dev.antigravity.fluidengine.sample

import android.graphics.Color as Pixel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Archive, E-176. Il primo foglio è rosso a sinistra e azzurro a destra, la foto è il contrario. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R39E176ModalSheetGlassTest : R39TabletGlass() {
  @Test @Config(qualifiers = PortraitS9) fun verticale() = measure()
  @Test @Config(qualifiers = LandscapeS9) fun orizzontale() = measure()

  @Test @Config(qualifiers = PortraitS9) fun avvisoVerticale() = alert()
  @Test @Config(qualifiers = LandscapeS9) fun avvisoOrizzontale() = alert()

  private enum class Child { Portal, Sheet }
  private var theme by mutableStateOf(ThemeMode.LIGHT)
  private var child by mutableStateOf<Child?>(null)
  private val subtitle = "Trascina per riordinare"

  private fun Modifier.colors(left: Color, right: Color) = background(left).drawBehind {
    drawRect(right, Offset(size.width / 2, 0f), Size(size.width / 2, size.height))
  }

  // L'editor ha invertito i colori della foto. Anche l'avviso deve vedere la modifica.
  private fun alert() {
    var asking by mutableStateOf(false)
    val title = "Sostituire?"
    // Con il ciano acceso l'avviso scuro diventa opaco per proteggere il testo rosso (F6C.20).
    // Rosso scuro e blu permettono di distinguere l'immagine anche dentro il vetro.
    // AD-2 (E-179): sul tema chiaro la pellicola chiara sopra un fondo scuro è piena, come sopra una foto chiara, e non
    // lascia vedere niente. Lì l'editor è chiaro, rosa e azzurro: la pellicola resta quella di serie e lo si vede.
    var edit by mutableStateOf(Color(0xFFB00000))
    var other by mutableStateOf(Color.Blue)
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = theme, dynamicColorEnabled = false)) {
        val host = rememberFluidGlassModalHostState()
        val photo = rememberGlassBackdrop()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(photo).colors(other, edit))
            FluidGlassModalPortal(
              visible = true, onDismissRequest = {},
              presentation = FluidGlassModalPresentation.FullScreen, paneTitle = "Editor",
            ) {
              Box(Modifier.fillMaxWidth().height(1300.dp).colors(edit, other)) {
                if (asking) FluidAlert(
                  onDismissRequest = { asking = false }, title = title,
                  actions = listOf(FluidAlertAction("Annulla", { asking = false })),
                )
              }
            }
            FluidGlassModalHost(host, photo)
          }
        }
      }
    }
    val failures = mutableListOf<String>()
    for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
      val light = mode == ThemeMode.LIGHT
      compose.runOnUiThread {
        theme = mode
        edit = if (light) Color(0xFFFFA8A8) else Color(0xFFB00000)
        other = if (light) Color(0xFFA8A8FF) else Color.Blue
      }
      settle()
      val x = width / 2 - 200
      val y = height / 4
      val before = shot("editor-$mode")
      val red = before.getPixel(x, y)
      before.recycle()
      val painted = edit.toArgb()
      assertTrue("modifica visibile", Pixel.red(red) == Pixel.red(painted) && Pixel.blue(red) < Pixel.blue(painted) + 15)
      compose.runOnUiThread { asking = true }
      settle()
      val titleBox = compose.onNodeWithText(title, useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
      val image = shot("avviso-$mode")
      val outside = image.getPixel(x, y)
      val inside = image.getPixel(x, titleBox.center.y.toInt())
      val right = image.getPixel(width - x, titleBox.center.y.toInt())
      image.recycle()
      val line = "avviso $mode editor=%08x vetro=%08x/%08x".format(outside, inside, right)
      println(line)
      // Fuori dall'avviso l'editor si vede scurito dal velo, e resta rosso.
      val dimmed = if (light) Pixel.red(outside) >= Pixel.red(painted) || Pixel.red(outside) - Pixel.blue(outside) < 20
        else Pixel.red(outside) !in 100..170 || Pixel.blue(outside) > 30
      if (dimmed) failures += "editor: $line"
      if (Pixel.red(inside) - Pixel.blue(inside) < 10 || Pixel.blue(right) - Pixel.red(right) < 10) failures += "vetro: $line"
      checkRest(failures)
      compose.runOnUiThread { asking = false }
      settle()
      val after = shot("ritorno-editor-$mode")
      if (after.getPixel(x, y) != red) failures += "ritorno: $line"
      after.recycle()
    }
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }

  @Composable private fun Order() {
    Box(Modifier.fillMaxWidth().height(196.dp), contentAlignment = Alignment.Center) {
      Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }

  @Composable private fun Scene() {
    FluidTheme(EngineSettings(themeMode = theme, dynamicColorEnabled = false)) {
      val host = rememberFluidGlassModalHostState()
      val photo = rememberGlassBackdrop()
      CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
        Box(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize().glassBackdropSource(photo).colors(Color.Cyan, Color.Red))
          FluidGlassSheet(true, {}, detents = setOf(FluidSheetDetent.Height(480.dp)), paneTitle = "Converti in") {
            Box(Modifier.fillMaxSize().colors(Color.Red, Color.Cyan)) {
              FluidGlassModalPortal(
                visible = child == Child.Portal, onDismissRequest = { child = null },
                presentation = FluidGlassModalPresentation.Sheet, paneTitle = "Ordine dell'unione",
              ) { Order() }
              FluidGlassSheet(
                visible = child == Child.Sheet, onDismissRequest = { child = null },
                detents = setOf(FluidSheetDetent.Height(230.dp)), paneTitle = "Ordine dell'unione",
              ) { Order() }
            }
          }
          FluidGlassModalHost(host, photo)
        }
      }
    }
  }

  private fun measure() {
    compose.setContent { Scene() }
    val failures = mutableListOf<String>()
    for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
      compose.runOnUiThread { theme = mode }
      settle()
      val x = width / 2 - 380
      val y = height - 760
      val before = shot("primo-$mode")
      val red = before.getPixel(x, y)
      before.recycle()
      assertTrue("il foglio sotto dev'essere rosso", Pixel.red(red) > 240 && Pixel.blue(red) < 15)
      for (type in Child.entries) {
        compose.runOnUiThread { child = type }
        settle()
        val tag = "fogli-$mode-$type"
        val image = shot(tag)
        val lower = image.getPixel(x, y)
        val left = image.getPixel(x, height - 230)
        val right = image.getPixel(width - x, height - 230)
        val text = compose.onNodeWithText(subtitle, useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
        val ratio = R39GlassLegibilityBench.markContrast(image, text)
        image.recycle()
        checkRest(failures)
        val values = "$tag sotto=%08x vetro=%08x/%08x testo=%.2f".format(lower, left, right, ratio)
        println(values)
        // Il velo toglie il 23% sul chiaro e il 31% sullo scuro. Sotto il vetro si scambierebbero i colori
        // se il foglio in alto leggesse la fotografia, anche lasciando visibile il foglio in basso.
        val expected = if (mode == ThemeMode.LIGHT) 196 else 176
        if (Pixel.red(lower) !in expected - 3..expected + 3 || Pixel.blue(lower) > 3) failures += "primo foglio: $values"
        if (Pixel.red(left) - Pixel.blue(left) < 10 || Pixel.blue(right) - Pixel.red(right) < 10) failures += "campione: $values"
        if (ratio < 4.5f) failures += "testo: $values"
        compose.runOnUiThread { child = null }
        settle()
        val after = shot("ritorno-$mode-$type")
        if (after.getPixel(x, y) != red) failures += "ritorno: $values"
        after.recycle()
      }
    }
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }
}

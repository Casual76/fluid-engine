@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.adaptive

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.sample.GlassBenchDevice
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.sample.R391Optics
import dev.antigravity.fluidengine.sample.R391Window
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.backdrops.emptyBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.drawBackdrop
import java.io.File
import java.io.FileOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * M-216 di Pampa Mail · Il meccanismo, da solo. Compose passa a tutti i livelli lo stesso `GraphicsLayerScope`. Il livello
 * che posa una lastra di vetro legge la sua forma, che può dipendere da uno **stato derivato** (se un tasto della barra è
 * premuto): se il derivato si ricalcola lì con una scrittura in sospeso, Compose aggiorna in mezzo gli altri livelli che
 * leggono quella scrittura, e al ritorno la lastra trova le loro proprietà. Le deve rimettere a riposo prima di scrivere le
 * sue, o resta con l'opacità, il posto o la sfocatura di un altro finché qualcosa non la riposa.
 *
 * Qui un layout scrive lo stato e subito dopo posa la lastra, come la barra che si riforma mentre il titolo della pagina
 * cambia posto. La lastra è un quadrato rosso: deve vedersi tutto, al suo posto e netto.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w300dp-h300dp-port-mdpi", application = GlassBenchDevice::class,
  shadows = [GlassBenchHeap::class, R391Optics::class])
class M216GlassLayerFromRestTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val window by lazy { R391Window(compose) }
  private var glassShown by mutableStateOf(false)

  /** Letto dal livello dell'altro elemento, scritto dal layout subito prima di posare la lastra. */
  private var moved by mutableStateOf(false)
  private var pressed by mutableStateOf(0)

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() {
    window.close()
    FluidGlassDiagnostics.resetForTesting()
  }

  @Composable private fun Slab() {
    // La forma passa da un derivato, come quella della lastra di più tasti (`FluidGlassRestPlane`, premuta o no).
    val held = remember { derivedStateOf { pressed > 0 } }
    val round = remember { RoundedCornerShape(12.dp) }
    val square = remember { RoundedCornerShape(0.dp) }
    val shape: () -> Shape = remember { { if (held.value) round else square } }
    Box(Modifier.size(100.dp).drawBackdrop(emptyBackdrop(), shape, effects = {}, highlight = null, shadow = null,
      onDrawSurface = { drawRect(Color.Red) }))
  }

  private fun show(other: GraphicsLayerScope.() -> Unit) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      window.view = LocalView.current
      Box(Modifier.fillMaxSize().background(Color.White)) {
        Box(Modifier.size(40.dp).graphicsLayer { if (moved) other() }.background(Color.Blue))
        Layout(content = { if (glassShown) Slab() }) { measurables, constraints ->
          val glass = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
          layout(constraints.maxWidth, constraints.maxHeight) {
            if (glass.isNotEmpty()) moved = true
            glass.forEach { it.place(100, 100) }
          }
        }
      }
    }
    repeat(3) { window.step() }
  }

  /** I pixel rossi pieni dentro il quadrato della lastra, e quelli rossi fuori. */
  private fun red(name: String): Pair<Int, Int> {
    val image = window.image()
    var inside = 0
    var outside = 0
    for (y in 0 until image.height) for (x in 0 until image.width) {
      val pixel = image.getPixel(x, y)
      if (AndroidColor.red(pixel) > 240 && AndroidColor.green(pixel) < 12 && AndroidColor.blue(pixel) < 12) {
        if (x in 100..199 && y in 100..199) inside++ else outside++
      }
    }
    val folder = File("build/m-216/livello").apply { mkdirs() }
    FileOutputStream(File(folder, "$name.png")).use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    image.recycle()
    return inside to outside
  }

  private fun check(name: String, other: GraphicsLayerScope.() -> Unit) {
    show(other)
    glassShown = true
    repeat(2) { window.step() }
    val first = red("$name-subito")
    repeat(30) { window.step() }
    val still = red("$name-fermo")
    println("M-216 livello $name: subito $first, da fermo $still")
    assertTrue("$name: la lastra non ha cambiato lo stato dell'altro livello", moved)
    assertEquals("$name: da ferma la lastra è intera e al suo posto (dentro, fuori)", 10_000 to 0, still)
    assertEquals("$name: e lo è dal primo fotogramma (dentro, fuori)", 10_000 to 0, first)
  }

  @Test fun `l'opacità zero di un altro livello non spegne la lastra`() = check("opacita") { alpha = 0f }

  @Test fun `l'opacità a metà di un altro livello non scolora la lastra`() = check("mezza-opacita") { alpha = 0.4f }

  @Test fun `lo spostamento di un altro livello non sposta la lastra`() = check("spostamento") { translationX = 32f; translationY = -20f }

  @Test fun `la scala di un altro livello non ingrandisce la lastra`() = check("scala") { scaleX = 1.7f; scaleY = 1.7f }

  @Test fun `la rotazione di un altro livello non gira la lastra`() = check("rotazione") { rotationZ = 20f }

  @Test fun `la sfocatura di un altro livello non sfoca la lastra`() = check("sfocatura") { renderEffect = BlurEffect(12f, 12f, TileMode.Decal) }

  /** La stessa lastra senza niente in sospeso: la misura di riferimento. */
  @Test fun `senza altri livelli che cambiano la lastra è intera`() = check("riferimento") { }
}

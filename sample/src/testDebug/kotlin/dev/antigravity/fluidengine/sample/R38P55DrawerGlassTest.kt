@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidDrawer
import dev.antigravity.fluidengine.ui.fluid.FluidDrawerState
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidDrawerState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import kotlin.math.abs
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
 * R38 · P-55 (PampAI). Il cassetto [FluidDrawer] sopra una pagina nitida era troppo trasparente (vetro
 * `GlassDefaults.panelOptics(overSharpPage = true)`: le righe della pagina si leggevano sotto il testo), e la testa teneva
 * 20 dp ai lati contro gli 8 della lista: un campo o un tasto in testa era più stretto del velo delle righe sotto.
 *
 * Si corregge dentro il cassetto, non in `panelOptics` (che usano anche sette altri componenti): un fondo del lato del vetro
 * steso sul pannello, come quello della barra laterale aperta a mano (ENG-NEW-04), e la testa a filo con la lista.
 *
 * **Cosa misura Robolectric.** Il vetro vero non si disegna: resta quello di riserva. La prova guarda quello che il cassetto
 * stende da sé: i pixel del pannello sopra un'asta nera e sopra un'asta bianca della pagina (devono essere quasi uguali: la
 * pagina non si legge), e la distanza dal bordo del contenuto della testa e delle righe.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h915dp-port-xhdpi")
class R38P55DrawerGlassTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private lateinit var drawer: FluidDrawerState
  private val out = File("build/r38-p55").apply { mkdirs() }

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  /** Una pagina di aste verticali nere e bianche, larghe 8 dp, e il cassetto sopra. */
  private fun scene(dark: Boolean) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val page = rememberGlassBackdrop()
        drawer = rememberFluidDrawerState()
        Box(Modifier.fillMaxSize()) {
          Row(Modifier.fillMaxSize().glassBackdropSource(page)) {
            repeat(60) { Box(Modifier.width(8.dp).fillMaxHeight().background(if (it % 2 == 0) Color.Black else Color.White)) }
          }
          FluidDrawer(
            state = drawer,
            backdrop = page,
            paneTitle = "Cartelle",
            header = { Box(Modifier.fillMaxWidth().height(40.dp).testTag("testa")) },
          ) {
            items(2) { Box(Modifier.fillMaxWidth().height(40.dp).testTag("riga-$it")) }
          }
        }
      }
    }
    compose.frames(20)
    compose.runOnIdle { drawer.open() }
    compose.frames(80)
  }

  private fun luma(pixel: Int): Float =
    0.299f * AndroidColor.red(pixel) + 0.587f * AndroidColor.green(pixel) + 0.114f * AndroidColor.blue(pixel)

  /**
   * Quanto cambia il pixel del pannello (sotto le righe, dove non c'è contenuto) passando da un'asta nera a una bianca,
   * da 0 (la pagina non si vede) a 255 (si vede intera).
   */
  private fun pageShowThrough(image: Bitmap, density: Float): Float {
    val rows = compose.onNodeWithTag("riga-1").fetchSemanticsNode().boundsInRoot
    val y = (rows.bottom + 80f * density).toInt()
    // Le aste partono dal bordo della finestra (a sinistra in LTR): la 2·k è nera, la 2·k+1 bianca. 8 dp = 16 px.
    val stripe = 8f * density
    val black = (rows.left + stripe * 2 + stripe / 2).let { x -> (kotlin.math.floor(x / (2 * stripe)) * 2 * stripe + stripe / 2).toInt() }
    val white = black + stripe.toInt()
    return abs(luma(image.getPixel(white, y)) - luma(image.getPixel(black, y)))
  }

  private fun lightCase(dark: Boolean): Float {
    scene(dark)
    val density = compose.activity.resources.displayMetrics.density
    val image = compose.windowImage(view)
    val show = pageShowThrough(image, density)
    File(out, "pannello-${if (dark) "scuro" else "chiaro"}.txt").writeText("la pagina si vede per %.1f su 255\n".format(show))
    println("R38P55 ${if (dark) "scuro" else "chiaro"}: la pagina si vede per %.1f su 255".format(show))
    return show
  }

  @Test fun `sopra una pagina nitida il pannello non lascia leggere le aste, in chiaro`() {
    val show = lightCase(dark = false)
    assertTrue("la pagina nitida si legge sotto il pannello (%.1f su 255)".format(show), show <= 40f)
  }

  @Test fun `sopra una pagina nitida il pannello non lascia leggere le aste, in scuro`() {
    val show = lightCase(dark = true)
    assertTrue("la pagina nitida si legge sotto il pannello (%.1f su 255)".format(show), show <= 40f)
  }

  @Test fun `la testa sta alla stessa distanza dal bordo del pannello della lista`() {
    scene(dark = false)
    val head = compose.onNodeWithTag("testa").fetchSemanticsNode().boundsInRoot
    val row = compose.onNodeWithTag("riga-0").fetchSemanticsNode().boundsInRoot
    println("R38P55 testa da %.1f a %.1f px, riga da %.1f a %.1f px".format(head.left, head.right, row.left, row.right))
    assertEquals("il bordo d'inizio della testa e della lista", row.left, head.left, 0.5f)
    assertEquals("il bordo di fine della testa e della lista", row.right, head.right, 0.5f)
  }
}

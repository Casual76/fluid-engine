package dev.antigravity.fluidengine.sample.r39

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.navigation.NavHostController
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.navigateToPeer
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.page.FluidPeerMove
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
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
 * R39 · **M-166** (Pampa Mail, F6.6 Giro 0, critico C2) · Al 200% di dimensione del testo il titolo grande su due righe
 * («Le notifiche non arrivano?») usciva dal bordo sinistro: `translationX = morphState.headingCompensation()` sulla copia
 * della lista lo spostava a sinistra, troncando l'inizio delle righe («ifiche non / no?»).
 *
 * Qui, su un telefono di 411 dp con `fontScale = 2`, la pagina del titolo lungo sta fra due schede (passi fra pari di
 * `FluidNavHost`, come le zone di Mail), che non hanno scritte nella fascia del titolo: l'inchiostro misurato è solo il suo.
 * - a riposo, dopo ogni passo (da destra e da sinistra), il titolo ha due righe e il suo inchiostro comincia al margine
 *   del titolo (il bordo sinistro del suo nodo), non prima: niente compensazione fuori dal passo;
 * - durante il passo, in ogni fotogramma, l'inchiostro non comincia mai prima di quel margine (la compensazione tiene
 *   intere le prime lettere e non porta il titolo oltre il bordo).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w411dp-h891dp-xxhdpi", fontScale = 2f)
class R39M166LargeTitleEdgeTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var nav: NavHostController
  private val tabs = listOf("a", "titolo", "c")
  private val title = "Le notifiche non arrivano?"

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun show(start: String) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val controller = rememberFluidNavController()
        nav = controller
        FluidNavHost(
          navController = controller,
          startDestination = start,
          peer = FluidPeerMove { from, to ->
            val i = tabs.indexOf(from.destination.route)
            val j = tabs.indexOf(to.destination.route)
            if (i < 0 || j < 0) 0 else j - i
          },
        ) {
          composable("a") { Box(Modifier.fillMaxSize().background(Color.White)) }
          composable("titolo") {
            FluidScreen(title = title) {
              // Le righe stanno in basso, lontane dalla fascia del titolo.
              items(4) { Text("Controlla le impostazioni di sistema ($it)") }
            }
          }
          composable("c") { Box(Modifier.fillMaxSize().background(Color.White)) }
        }
      }
    }
    R39Pixels.settle(compose, 1_500)
  }

  private fun heading(): SemanticsNode? =
    compose.onAllNodes(hasText(title) and isHeading(), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()

  private fun lines(node: SemanticsNode): Int {
    val results = mutableListOf<TextLayoutResult>()
    node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
    return results.firstOrNull()?.lineCount ?: -1
  }

  private fun deviceFrame(): Bitmap? {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    return R39Pixels.copyWindow(compose.activity)
  }

  private class Rest(val left: Int, val band: android.graphics.Rect, val ink: R39Pixels.Ink)

  /** A riposo: il nodo del titolo, il suo inchiostro e la fascia (tutta la larghezza) dove cercarlo nei fotogrammi. */
  private fun rest(label: String, trace: StringBuilder): Rest {
    val node = heading() ?: error("$label: il titolo grande non c'è\n$trace")
    assertEquals("$label: il titolo grande deve stare su due righe al 200%", 2, lines(node))
    val image = R39Pixels.copyWindow(compose.activity) ?: error("$label: la finestra non si copia")
    val b = node.boundsInRoot
    val band = R39Pixels.rect(0f, b.top, image.width.toFloat(), b.bottom, image)
    val ink = R39Pixels.ink(image, band, R39Pixels.background(image, band)) ?: error("$label: nessun inchiostro nel titolo\n$trace")
    save(image, label)
    trace.appendLine("$label: nodo ${b.left.toInt()}..${b.right.toInt()} x ${b.top.toInt()}..${b.bottom.toInt()} righe ${lines(node)} inchiostro $ink")
    // L'inizio delle righe al margine del titolo, non prima (un pixel di antialias).
    assertTrue("$label: a riposo il titolo comincia prima del suo margine (${ink.left} < ${b.left}):\n$trace", ink.left >= b.left.toInt() - 1)
    assertTrue("$label: a riposo il titolo esce a destra:\n$trace", ink.right <= image.width - 1)
    image.recycle()
    return Rest(b.left.toInt(), band, ink)
  }

  private fun save(image: Bitmap, label: String) {
    File("build/r39-m166").apply { mkdirs() }.let { dir ->
      File(dir, "$label.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
  }

  /** Un passo verso [route], fotogramma per fotogramma: il più a sinistra dove l'inchiostro del titolo comincia. */
  private fun step(route: String, label: String, margin: Int, band: android.graphics.Rect, trace: StringBuilder) {
    compose.runOnUiThread { nav.navigateToPeer(route) }
    var worst = Int.MAX_VALUE
    var worstFrame = -1
    var background = -1
    for (frame in 0 until 48) {
      val image = deviceFrame() ?: continue
      if (background == -1) background = R39Pixels.background(image, band)
      val ink = R39Pixels.ink(image, band, background)
      if (ink != null && ink.left < worst) {
        worst = ink.left
        worstFrame = frame
        save(image, "$label-peggiore")
      }
      if (frame % 6 == 0) trace.appendLine("  $label f$frame inchiostro $ink")
      image.recycle()
    }
    R39Pixels.settle(compose, 800)
    trace.appendLine("$label: il più a sinistra x=$worst (fotogramma $worstFrame), margine $margin")
    println("R39 M-166\n$trace")
    assertTrue(
      "$label: durante il passo il titolo comincia prima del margine (x=$worst < $margin, fotogramma $worstFrame):\n$trace",
      worst == Int.MAX_VALUE || worst >= margin - 1,
    )
  }

  @Test fun `al 200 per cento il titolo su due righe non esce dal bordo sinistro`() {
    val trace = StringBuilder()
    show(start = "titolo")
    val first = rest("riposo-iniziale", trace)
    // Andata a destra (la pagina del titolo esce a sinistra) e ritorno da destra: entra dal bordo sinistro, con la
    // compensazione.
    compose.runOnUiThread { nav.navigateToPeer("c") }
    R39Pixels.settle(compose, 1_000)
    step("titolo", "da-c-entra-da-sinistra", first.left, first.band, trace)
    val back = rest("riposo-dopo-c", trace)
    assertEquals("dopo il passo il titolo torna dov'era:\n$trace", first.ink.left.toFloat(), back.ink.left.toFloat(), 2f)
    // Dall'altra parte: entra dal bordo destro, senza compensazione.
    compose.runOnUiThread { nav.navigateToPeer("a") }
    R39Pixels.settle(compose, 1_000)
    step("titolo", "da-a-entra-da-destra", first.left, first.band, trace)
    val again = rest("riposo-dopo-a", trace)
    assertEquals("dopo il passo il titolo torna dov'era:\n$trace", first.ink.left.toFloat(), again.ink.left.toFloat(), 2f)
    println("R39 M-166\n$trace")
  }
}

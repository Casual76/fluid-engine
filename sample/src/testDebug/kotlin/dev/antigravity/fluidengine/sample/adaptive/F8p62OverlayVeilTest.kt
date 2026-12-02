package dev.antigravity.fluidengine.sample.adaptive

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidSearchField
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabRole
import dev.antigravity.fluidengine.ui.fluid.FluidTabSearchActivation
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.History
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.62 · La richiesta **M-78 di Pampa Mail**: l'`overlay` di `FluidScreen` sta sotto la barra e sotto il suo velo
 * (nell'host delle pagine la barra si disegna sopra le pagine). Una `FluidJumpPill` posata «sotto la barra di stato»,
 * come diceva la sua scheda, restava coperta: non si vedeva ma si toccava. `FluidScreenDefaults.topOverlayInset()` dice
 * dove il velo finisce.
 *
 * La prova misura il velo vero: nell'overlay una striscia verde alta quanto la pagina, sopra una lista rossa scorsa
 * (così il velo c'è). Dove il velo la copre il verde cambia; da `topOverlayInset()` in giù resta verde pieno. E
 * appena sotto la riga dei tasti (dove la pillola stava prima) è coperta: il difetto di M-78.
 * La barra di stato è finta (48 px, 24 dp), ridata dopo ogni cambio come in `F8p62StatusBarToolbarTest`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h1280dp-xhdpi")
class F8p62OverlayVeilTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var root: View
  private var inset = 0.dp
  private var barHeight = 0.dp

  private val items = listOf(
    FluidTabItem("recenti", "Recenti", FluidIcons.History),
    FluidTabItem("posta", "Posta", FluidIcons.Folder),
    FluidTabItem("cerca", "Cerca", FluidIcons.Search, role = FluidTabRole.Search),
  )

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun statusBar() {
    compose.runOnUiThread { installFakeStatusBar(root) }
    advance(400)
  }

  /** La casella di Mail: la lista scorsa sotto la barra, e nell'overlay la striscia verde. */
  private fun show(search: Boolean) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        root = LocalView.current
        FluidAdaptiveNavigation(items, "posta", onSelect = {},
          searchActivation = FluidTabSearchActivation.SearchTabSelection,
          searchBarContent = { field -> FluidSearchField("", {}, field, placeholder = "Cerca", autoFocus = false) },
        ) {
          FluidPageHost(stack = listOf("casella"), onBack = {}) {
            var query by remember { mutableStateOf("") }
            val list = rememberLazyListState()
            LaunchedEffect(Unit) { list.scrollToItem(6) }
            inset = FluidScreenDefaults.topOverlayInset()
            barHeight = FluidScreenDefaults.topBarHeight()
            FluidScreen(title = "Posta in arrivo", onBack = {}, listState = list, toolbar = {
              title()
              if (search) search(FluidSearchSpec.search(query, { query = it }, prompt = "Cerca nella posta"))
            }, overlay = {
              Box(Modifier.align(Alignment.TopCenter).width(24.dp).fillMaxHeight().background(Color.Green)
                .testTag("striscia"))
            }) {
              repeat(40) {
                item { Box(Modifier.fillMaxWidth().height(64.dp).background(Color.Red)) }
              }
            }
          }
        }
      }
    }
    advance(400)
    statusBar()
    advance(600)
    statusBar()
  }

  private fun capture(): Bitmap {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread { PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    return image
  }

  private fun green(pixel: Int): Boolean =
    abs(android.graphics.Color.red(pixel)) + abs(android.graphics.Color.green(pixel) - 255) +
      abs(android.graphics.Color.blue(pixel)) <= 6

  /** Il centro della striscia alla quota [y] (dp dalla cima della finestra): verde pieno, o coperto dal velo. */
  private fun Bitmap.greenAt(y: Dp): Boolean {
    val density = compose.activity.resources.displayMetrics.density
    val strip = compose.onNodeWithTag("striscia").fetchSemanticsNode().boundsInWindow
    val x = ((strip.left + strip.right) / 2).toInt()
    return green(getPixel(x, (y.value * density).toInt().coerceIn(0, height - 1)))
  }

  /** Il profilo della striscia, ogni 2 dp dalla cima fino a 48 dp sotto [inset]: per capire dove finisce il velo. */
  private fun profile(image: Bitmap, what: String) {
    val density = compose.activity.resources.displayMetrics.density
    val strip = compose.onNodeWithTag("striscia").fetchSemanticsNode().boundsInWindow
    val x = ((strip.left + strip.right) / 2).toInt()
    val line = StringBuilder("M78 $what: inset=$inset barra=$barHeight striscia=$strip finestra=${image.width}x${image.height}")
    line.append(System.lineSeparator())
    var y = 0
    while (y <= (inset.value + 48).toInt()) {
      val pixel = image.getPixel(x, (y * density).toInt().coerceIn(0, image.height - 1))
      line.append("M78 $what y=$y ").append(String.format("#%08X", pixel)).append(if (green(pixel)) " verde" else "").append(System.lineSeparator())
      y += 2
    }
    println(line)
  }

  /**
   * Il patto di M-78: da [inset] in giù l'overlay si vede intero (il bordo del velo è sfumato su un pixel: si guarda da
   * 2 dp sotto). Con [hostVeil] (il rail: la barra dell'host disegna il suo velo sopra le pagine, e quindi sopra
   * l'overlay) anche il difetto: subito sotto la riga dei tasti, dove la scheda diceva di posare la pillola, il velo la
   * copre, e 16 dp sopra [inset] c'è ancora. Col telefono e con la tab bar in alto la cattura di Robolectric non mostra il
   * velo sopra l'overlay (il profilo stampato lo dice): lì si prova solo il patto.
   */
  private fun check(what: String, hostVeil: Boolean) {
    val image = capture()
    profile(image, what)
    assertTrue("$what: lo spazio è oltre la riga dei tasti ($inset, riga fino a $barHeight)", inset > barHeight)
    for (step in 2..42 step 4) {
      assertTrue("$what: a ${inset + step.dp} l'overlay non è sotto il velo", image.greenAt(inset + step.dp))
    }
    if (!hostVeil) return
    assertTrue("$what: subito sotto la riga dei tasti ($barHeight) il velo copre l'overlay", !image.greenAt(barHeight + 4.dp))
    assertTrue("$what: 16 dp sopra topOverlayInset il velo c'è ancora", !image.greenAt(inset - 16.dp))
  }

  @Test fun `rail, host e solo titolo`() {
    show(search = false)
    check("rail, titolo", hostVeil = true)
  }

  @Test fun `rail, host e ricerca nella barra (i casi di E-47)`() {
    show(search = true)
    check("rail, ricerca", hostVeil = true)
  }

  @Test @Config(qualifiers = "w400dp-h860dp-xhdpi")
  fun `telefono, host e la pillola delle schede`() {
    show(search = false)
    check("telefono", hostVeil = false)
  }

  @Test @Config(qualifiers = "w1280dp-h800dp-xhdpi")
  fun `tablet in orizzontale, tab bar in alto`() {
    show(search = true)
    check("tab bar in alto", hostVeil = false)
  }
}

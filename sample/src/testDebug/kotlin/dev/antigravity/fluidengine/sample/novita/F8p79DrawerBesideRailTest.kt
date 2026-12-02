package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationOptions
import dev.antigravity.fluidengine.ui.fluid.FluidDrawer
import dev.antigravity.fluidengine.ui.fluid.FluidDrawerState
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarRow
import dev.antigravity.fluidengine.ui.fluid.currentGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidDrawerState
import dev.antigravity.fluidengine.ui.fluid.railInset
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.79 (M-93, Pampa Mail) · Il pannello laterale accanto al rail: su un tablet la navigazione adattiva ha il rail alla
 * sinistra e il pannello, composto alla radice, lo copriva (il rail restava sotto il velo e si intravedeva nel vetro; Mail lo
 * spostava da sé con `padding(start = rail)` e `clipToBounds`). Con `startInset` il pannello e il velo cominciano **dopo** il
 * rail, che resta scoperto e si tocca; il pannello esce dal bordo del rail e lo stesso bordo lo ritaglia.
 *
 * Finestra di 800 × 500 dp a densità 1 (un pixel è un dp), il «rail» è una colonna rossa larga 112 dp (il rail vero con i suoi
 * margini, [FluidAdaptiveNavigationOptions.railInset]); la pagina è bianca.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h500dp-mdpi")
class F8p79DrawerBesideRailTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var drawer: FluidDrawerState
  private var railTaps = 0
  private val rail = Color(0xFFE53935)

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun show(startInset: Dp?, direction: LayoutDirection = LayoutDirection.Ltr) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        CompositionLocalProvider(LocalLayoutDirection provides direction) {
          Screen(startInset)
        }
      }
    }
    compose.waitForIdle()
  }

  @Composable
  private fun Screen(startInset: Dp?) {
    val state = rememberFluidDrawerState()
    drawer = state
    val backdrop = currentGlassBackdrop()
    Box(Modifier.fillMaxSize().background(Color.White)) {
      // Il rail: una colonna rossa a inizio finestra, che si tocca.
      Box(
        Modifier
          .width(112.dp)
          .fillMaxHeight()
          .background(rail)
          .clickable { railTaps++ }
          .testTag("rail"),
      )
      val rows: LazyListScope.() -> Unit = {
        item {
          FluidSidebarRow(
            label = "Posta in arrivo",
            selected = true,
            onClick = {},
            icon = Icons.Rounded.Inbox,
            minHeight = FluidSidebarDefaults.ComfortableRowHeight,
          )
        }
      }
      if (startInset == null) {
        FluidDrawer(state = state, backdrop = backdrop, paneTitle = "Cartelle", content = rows)
      } else {
        FluidDrawer(state = state, backdrop = backdrop, paneTitle = "Cartelle", startInset = startInset, content = rows)
      }
    }
  }

  private fun panel() = compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Cartelle"))

  private fun open() {
    compose.runOnIdle { drawer.open() }
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(1_500)
    compose.waitForIdle()
    assertTrue(drawer.isOpen)
    assertEquals(1f, drawer.progress, 0.001f)
  }

  private fun window(): Bitmap {
    val decor = compose.activity.window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnIdle {
      PixelCopy.request(compose.activity.window, android.graphics.Rect(0, 0, decor.width, decor.height), bitmap, { result = it }, Handler(Looper.getMainLooper()))
    }
    compose.waitForIdle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    return bitmap
  }

  private fun near(expected: Color, seen: Color, tolerance: Float = 0.04f): Boolean =
    abs(expected.red - seen.red) < tolerance && abs(expected.green - seen.green) < tolerance && abs(expected.blue - seen.blue) < tolerance

  @Test
  fun `il numero da passare e' quello del rail, e zero dove il rail non c'e'`() {
    assertEquals(112.dp, FluidAdaptiveNavigationOptions().railInset(800.dp))
    assertEquals(0.dp, FluidAdaptiveNavigationOptions().railInset(400.dp))
  }

  @Test
  fun `senza startInset il pannello comincia al bordo della finestra, com'era`() {
    show(startInset = null)
    open()
    val bounds = panel().fetchSemanticsNode().boundsInWindow
    assertEquals("il pannello a 12 dp dal bordo", FluidSidebarDefaults.Margin.value, bounds.left, 1f)
    // Il velo copre anche il rail: nessuna delle due cose e' cambiata.
    assertFalse("il rail e' sotto il velo", near(rail, Color(window().getPixel(50, 250))))
  }

  @Test
  fun `con startInset il pannello comincia dopo il rail e il rail resta scoperto`() {
    show(startInset = 112.dp)
    open()
    val bounds = panel().fetchSemanticsNode().boundsInWindow
    assertEquals("il pannello comincia a 112 dp + 12 di margine", 124f, bounds.left, 1f)
    // La larghezza e' quella di serie (320 dp: il tetto dell'85% di 688 dp e' piu' in la).
    assertEquals(320f, bounds.width, 2f)
    val shot = window()
    assertTrue("il rail resta rosso, senza velo: ${Color(shot.getPixel(50, 250))}", near(rail, Color(shot.getPixel(50, 250))))
    assertTrue("e anche in alto e in basso", near(rail, Color(shot.getPixel(50, 20))) && near(rail, Color(shot.getPixel(50, 480))))
    // Il velo comincia sul bordo del rail: subito dopo la pagina e' scurita, lontano dal pannello pure.
    val beside = Color(shot.getPixel(114, 250))
    val far = Color(shot.getPixel(700, 250))
    assertFalse("la pagina accanto al rail e' velata: $beside", near(Color.White, beside))
    assertFalse("la pagina a destra del pannello e' velata: $far", near(Color.White, far))
  }

  @Test
  fun `il rail si tocca mentre il pannello e' aperto, e un tocco sulla pagina velata lo chiude`() {
    show(startInset = 112.dp)
    open()
    compose.onNodeWithTag("rail").performClick()
    compose.waitForIdle()
    assertEquals("il tocco arriva al rail", 1, railTaps)
    assertTrue("il pannello resta com'e': chiuderlo e' affare dell'app", drawer.isOpen)
    compose.onRoot().performTouchInput { click(Offset(760f, 250f)) }
    compose.waitForIdle()
    assertFalse("la pagina velata chiude il pannello", drawer.isOpen)
  }

  @Test
  fun `trascinato verso il rail il pannello esce dal suo bordo e non gli passa sopra`() {
    show(startInset = 112.dp)
    open()
    val start = Offset(400f, 250f)
    compose.onRoot().performTouchInput {
      down(start)
      moveTo(start + Offset(-40f, 0f))
      moveTo(start + Offset(-200f, 0f))
    }
    compose.waitForIdle()
    // Il pannello e' uscito di 200 px: la sua faccia starebbe in parte sul rail, ma lo stesso bordo del rail lo ritaglia
    // (il riquadro del nodo, ritagliato dal genitore, comincia a 112 dp: non prima).
    assertTrue("il pannello e' in uscita: ${drawer.progress}", drawer.progress < 0.8f)
    val left = panel().fetchSemanticsNode().boundsInWindow.left
    assertEquals("ritagliato sul bordo del rail: $left", 112f, left, 1f)
    val shot = window()
    assertTrue("il rail resta rosso anche col pannello in uscita: ${Color(shot.getPixel(60, 250))}", near(rail, Color(shot.getPixel(60, 250))))
    compose.onRoot().performTouchInput { up() }
    compose.waitForIdle()
  }

  @Test
  fun `da destra a sinistra il rail e' a destra e il pannello comincia prima di lui`() {
    show(startInset = 112.dp, direction = LayoutDirection.Rtl)
    open()
    val bounds = panel().fetchSemanticsNode().boundsInWindow
    assertEquals("il pannello finisce a 112 dp + 12 di margine dal bordo destro", 800f - 124f, bounds.right, 1f)
  }
}

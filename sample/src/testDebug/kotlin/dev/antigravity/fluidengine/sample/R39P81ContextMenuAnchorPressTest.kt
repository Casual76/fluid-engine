@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidContextAnchorPress
import dev.antigravity.fluidengine.ui.fluid.FluidContextMenuController
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenuAnchor
import dev.antigravity.fluidengine.ui.fluid.rememberFluidContextMenu
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * R39 · P-81 · Il parametro pubblico dell'ancora, per i casi particolari: `fluidContextMenuAnchor(controller, press = …)`.
 *
 * - [FluidContextAnchorPress.Immediate]: bagliore e gonfiore al tocco, come fino alla R38.
 * - [FluidContextAnchorPress.GlowOnly]: dopo l'attesa il bagliore si accende, ma l'elemento non si gonfia mai.
 * - [FluidContextAnchorPress.Delayed] (di serie): niente di niente prima dell'attesa, ne' bagliore ne' gonfiore.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xhdpi")
class R39P81ContextMenuAnchorPressTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var menu: FluidContextMenuController
  private var maxScale = 1f

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun scale(): Float = compose.runOnIdle { menu.lift.anchorScale.invoke() }

  private fun step(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      compose.waitForIdle()
      maxScale = maxOf(maxScale, scale())
    }
  }

  private fun show(press: FluidContextAnchorPress) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.DARK, dynamicColorEnabled = false) }, systemBars = false) {
        val modals = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
          Box(Modifier.fillMaxSize().background(Color.Black)) {
            menu = rememberFluidContextMenu(actions = { listOf(FluidContextAction("Copia") {}) })
            // Il fondo prima dell'ancora, come in una riga vera: il bagliore si disegna sopra il fondo e sotto il contenuto
            // dell'ancora (`GlassTouchHighlight.modifier`), quindi un fondo opaco dentro l'ancora lo coprirebbe tutto.
            Box(
              Modifier
                .padding(top = 300.dp, start = 60.dp)
                .size(200.dp, 96.dp)
                .background(Color(0xFF3A3A3C))
                .fluidContextMenuAnchor(menu, press = press)
                .pointerInput(menu) { detectTapGestures(onLongPress = { menu.open() }) }
                .testTag("elemento"),
            )
            FluidGlassModalHost(modals, backdrop = null)
          }
        }
      }
    }
    step(320)
    maxScale = 1f
  }

  private fun bounds(): Rect = compose.onNodeWithTag("elemento").fetchSemanticsNode().boundsInRoot
  private fun boundsInWindow(): Rect = compose.onNodeWithTag("elemento").fetchSemanticsNode().boundsInWindow

  private fun window(): Bitmap {
    val decor = compose.activity.window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnIdle {
      PixelCopy.request(compose.activity.window, android.graphics.Rect(0, 0, decor.width, decor.height), bitmap,
        { result = it }, Handler(Looper.getMainLooper()))
    }
    compose.waitForIdle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    return bitmap
  }

  /** La somma della luminosita' dentro l'elemento: il bagliore la alza. */
  private fun light(): Double {
    val b = window()
    val r = boundsInWindow()
    var sum = 0.0
    for (y in (r.top.toInt() + 4) until (r.bottom.toInt() - 4)) for (x in (r.left.toInt() + 4) until (r.right.toInt() - 4)) {
      val c = Color(b.getPixel(x, y))
      sum += c.red + c.green + c.blue
    }
    return sum
  }

  @Test fun `Immediate preme subito, come fino alla R38`() {
    show(FluidContextAnchorPress.Immediate)
    compose.onRoot().performTouchInput { down(bounds().center) }
    step(48)
    assertTrue("a 48 ms l'elemento e' gia' gonfio (${scale()})", scale() > 1.001f)
    compose.onRoot().performTouchInput { up() }
    step(400)
  }

  @Test fun `GlowOnly accende il bagliore dopo l'attesa e non gonfia mai`() {
    show(FluidContextAnchorPress.GlowOnly)
    val rest = light()
    compose.onRoot().performTouchInput { down(bounds().center) }
    step(48)
    val early = light()
    step(240)
    val held = light()
    step(500)
    assertTrue("la pressione lunga apre il menu anche cosi'", compose.runOnIdle { menu.isOpen })
    compose.onRoot().performTouchInput { up() }
    step(400)
    assertEquals("a 48 ms niente bagliore", rest, early, rest * 0.002)
    assertTrue("tenendo premuto il bagliore si accende ($rest -> $held)", held > rest * 1.01)
    assertEquals("l'elemento non si gonfia mai ($maxScale)", 1f, maxScale, 0f)
  }

  @Test fun `Delayed, di serie, niente bagliore prima dell'attesa`() {
    show(FluidContextAnchorPress.Delayed)
    val rest = light()
    compose.onRoot().performTouchInput { down(bounds().center) }
    step(48)
    val early = light()
    compose.onRoot().performTouchInput { up() }
    step(400)
    assertEquals("a 48 ms niente bagliore", rest, early, rest * 0.002)
    assertEquals("e niente gonfiore", 1f, maxScale, 0.0005f)
    assertFalse(compose.runOnIdle { menu.isOpen })
  }
}

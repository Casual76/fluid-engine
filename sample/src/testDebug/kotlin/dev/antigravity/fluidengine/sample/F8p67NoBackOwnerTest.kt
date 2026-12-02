package dev.antigravity.fluidengine.sample

import android.graphics.PixelFormat
import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.antigravity.fluidengine.aiui.aria.FluidAskAria
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaState
import dev.antigravity.fluidengine.aiui.aria.rememberFluidAskAriaState
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.currentGlassBackdrop
import dev.antigravity.fluidengine.ui.fluidphysics.FluidMorphMenuHost
import dev.antigravity.fluidengine.ui.fluidphysics.FluidMorphMenuState
import dev.antigravity.fluidengine.ui.fluidphysics.rememberFluidMorphMenuState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
 * F8.67 · **K-07.1 della Fluid Keyboard**: i componenti dell'engine in una finestra **senza proprietario del back**, come
 * quella di una tastiera (`InputMethodService`) o di un overlay. La vista sta in una finestra sua, col contesto
 * dell'applicazione: nessuna Activity sopra di lei, quindi né `NavigationEventDispatcherOwner` né
 * `OnBackPressedDispatcherOwner` (la prova lo controlla prima di tutto). Sulla base `BackHandler` di androidx lanciava
 * `IllegalStateException`: «Chiedi ad Aria» appena compare, il menu che si trasforma quando si apre. Questa classe usa solo
 * API che c'erano già: compila sulla base e lì cade.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h900dp-xhdpi")
class F8p67NoBackOwnerTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var view: ComposeView? = null
  private var owners: Pair<Any?, Any?>? = null
  private var composed = 0

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  @After fun stop() {
    view?.let { shown -> compose.runOnUiThread { compose.activity.windowManager.removeViewImmediate(shown) } }
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  private fun settle() {
    compose.waitForIdle()
    shadowOf(Looper.getMainLooper()).idle()
    compose.waitForIdle()
  }

  /** Una finestra come quella di una tastiera: la vista è la radice di una finestra sua, col contesto dell'applicazione. */
  private fun showWithoutBackOwner(content: @Composable () -> Unit) {
    compose.runOnUiThread {
      val activity = compose.activity
      val shown = ComposeView(activity.applicationContext).apply {
        // Il ciclo di vita e lo stato salvato, come li dà una tastiera alla sua vista; il back no.
        setViewTreeLifecycleOwner(activity)
        setViewTreeViewModelStoreOwner(activity)
        setViewTreeSavedStateRegistryOwner(activity)
        setContent {
          FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
            val navigation = LocalNavigationEventDispatcherOwner.current
            val pressed = LocalOnBackPressedDispatcherOwner.current
            SideEffect {
              owners = navigation to pressed
              composed++
            }
            content()
          }
        }
      }
      view = shown
      val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_APPLICATION, 0, PixelFormat.TRANSLUCENT,
      )
      activity.windowManager.addView(shown, params)
    }
    settle()
    val seen = owners
    assertTrue("la finestra si è composta", composed > 0 && seen != null)
    assertNull("nessun NavigationEventDispatcherOwner", seen!!.first)
    assertNull("nessun OnBackPressedDispatcherOwner", seen.second)
  }

  @Test fun `Chiedi ad Aria compare e si apre in una finestra senza proprietario del back`() {
    lateinit var aria: FluidAskAriaState
    showWithoutBackOwner {
      aria = rememberFluidAskAriaState()
      Box(Modifier.fillMaxSize()) {
        FluidAskAria(state = aria, turn = null, backdrop = currentGlassBackdrop(), onSend = {})
      }
    }
    compose.runOnUiThread { aria.openField() }
    settle()
    assertTrue("la superficie è aperta", aria.isOpen)
    compose.runOnUiThread { aria.onPageInteraction() }
    settle()
    assertFalse(aria.isOpen)
  }

  @Test fun `il menu che si trasforma si apre e si chiude in una finestra senza proprietario del back`() {
    lateinit var morph: FluidMorphMenuState
    var picked = 0
    showWithoutBackOwner {
      morph = rememberFluidMorphMenuState()
      Box(Modifier.fillMaxSize()) {
        FluidMorphMenuHost(state = morph, backdrop = currentGlassBackdrop())
      }
    }
    compose.runOnUiThread {
      morph.open(Rect(200f, 200f, 300f, 280f), "Menu", null, listOf(FluidContextAction("Uno") { picked++ }))
    }
    settle()
    assertTrue("il menu è aperto", morph.isOpen)
    compose.runOnUiThread { morph.dismiss() }
    settle()
    assertFalse(morph.isOpen)
    assertTrue(picked == 0)
  }
}

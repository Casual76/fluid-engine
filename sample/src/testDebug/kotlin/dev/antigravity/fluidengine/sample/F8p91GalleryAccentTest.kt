package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModel
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.AccentPreset
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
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

/** F8.91: the real gallery on the PC, with its previous brand injected for comparison. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h1050dp-xhdpi")
class F8p91GalleryAccentTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val previous = AccentPreset("fluid", "Fluid", Color(0xFF1F9E6E), Color(0xFF2ED8A0))

  @Before fun setup() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun reset() = FluidGlassDiagnostics.resetForTesting()

  @Test fun controlliChiariPrima() = captureTheme(ThemeMode.LIGHT, Scene.Controls, before = true)
  @Test fun controlliChiariDopo() = captureTheme(ThemeMode.LIGHT, Scene.Controls)
  @Test fun controlliScuriPrima() = captureTheme(ThemeMode.DARK, Scene.Controls, before = true)
  @Test fun controlliScuriDopo() = captureTheme(ThemeMode.DARK, Scene.Controls)
  @Test fun tastiChiariPrima() = captureTheme(ThemeMode.LIGHT, Scene.Buttons, before = true)
  @Test fun tastiChiariDopo() = captureTheme(ThemeMode.LIGHT, Scene.Buttons)
  @Test fun tastiScuriPrima() = captureTheme(ThemeMode.DARK, Scene.Buttons, before = true)
  @Test fun tastiScuriDopo() = captureTheme(ThemeMode.DARK, Scene.Buttons)
  @Test fun aspettoChiaro() = captureTheme(ThemeMode.LIGHT, Scene.Appearance)
  @Test fun aspettoScuro() = captureTheme(ThemeMode.DARK, Scene.Appearance)

  private enum class Scene { Controls, Buttons, Appearance }

  private fun captureTheme(mode: ThemeMode, scene: Scene, before: Boolean = false) {
    val settings = EngineSettings(themeMode = mode)
    val controls = GalleryEntry.Tab(RouteControls)
    val pages = when (scene) {
      Scene.Controls -> listOf(controls)
      Scene.Buttons -> listOf(controls, GalleryEntry.Page(GalleryPage.ButtonStyles))
      Scene.Appearance -> listOf(GalleryEntry.Tab(RouteSettings))
    }
    compose.setContent {
      val navigation = remember { GalleryNav(pages) }
      // La pagina dei tasti e del foglio supera il limite del compilatore Skia di Robolectric con Liquid.
      val material = if (scene == Scene.Buttons) FluidGlassModel.Classic else FluidGlassModel.Liquid
      CompositionLocalProvider(LocalFluidGlassModel provides material) {
        if (before) {
          FluidTheme(settings, brand = previous) {
            Gallery(settings, {}, nav = navigation, tools = remember { GalleryTools() })
          }
        } else {
          FluidTheme(settings) {
            Gallery(settings, {}, nav = navigation, tools = remember { GalleryTools() })
          }
        }
      }
    }

    val side = if (mode == ThemeMode.LIGHT) "chiaro" else "scuro"
    val prefix = if (before) "prima" else "dopo"
    settle()
    when (scene) {
      Scene.Controls -> {
        scroll("switches-header")
        compose.onNodeWithText("Interruttore acceso").assertIsDisplayed()
        capture("$prefix-$side-controlli.png")
      }
      Scene.Buttons -> {
        scroll("styles-header")
        capture("$prefix-$side-tasti.png")
        scroll("sheet-bar")
        compose.onNodeWithTag("buttons-open-sheet").performClick()
        settle()
        compose.onNodeWithTag("buttons-sheet-icon").assertIsDisplayed()
        capture("$prefix-$side-foglio.png")
      }
      Scene.Appearance -> {
        scroll("fluid-appearance-accent")
        compose.onNodeWithContentDescription("Pampa").assertIsSelected()
        capture("$prefix-$side-aspetto.png")
      }
    }
  }

  private fun scroll(key: String) {
    compose.onAllNodes(hasScrollToKeyAction()).onFirst().performScrollToKey(key)
    settle()
  }

  private fun settle() {
    repeat(45) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun capture(name: String) {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread {
      PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy $name", PixelCopy.SUCCESS, result)
    val file = File("build/f8-91-catture", name)
    file.parentFile.mkdirs()
    file.outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
  }
}

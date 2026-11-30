package dev.antigravity.fluidengine.map

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R10-A · Le catture prima/dopo della mappa col testo di sistema grande, nel formato telefono (411 × 891 dp): la scheda di
 * un luogo al 100% e al 200%, in chiaro e in scuro, e i crediti sulla mappa al 130% e al 200%. La mappa è quella disegnata
 * a mano delle prove (MapLibre non gira sul computer). Girano solo con `R10A_CATTURE=<cartella>`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R10aMapCattureTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val dir: File? = System.getenv("R10A_CATTURE")?.let { File(it).apply { mkdirs() } }
  private val santaCroce = FluidGeoPoint(43.76870, 11.26220)

  private fun show(dark: Boolean, content: @Composable () -> Unit) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) }) {
        CompositionLocalProvider(LocalFluidMapEngine provides remember { FluidSketchMapEngine() }) {
          val host = rememberFluidGlassModalHostState()
          CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
              content()
              FluidGlassModalHost(state = host, backdrop = null)
            }
          }
        }
      }
    }
    var t = 0L
    while (t < 1_500) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16))
      t += 16
    }
  }

  private fun shot(name: String) {
    val window = compose.activity.window
    val view = window.decorView
    val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    File(dir!!, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  private fun card(dark: Boolean, name: String) {
    show(dark) {
      Box(Modifier.fillMaxWidth().padding(top = 80.dp)) {
        FluidMapPlaceCard(FluidMapPlace("Santa Croce", santaCroce, subtitle = "Firenze · 2 foto"), onDirections = {})
      }
    }
    shot(name)
  }

  @Test fun schedaDelLuogoAlCento() {
    assumeTrue(dir != null)
    card(dark = false, "luogo-100-chiaro")
  }

  @Test fun schedaDelLuogoAlCentoScuro() {
    assumeTrue(dir != null)
    card(dark = true, "luogo-100-scuro")
  }

  @Test @Config(fontScale = 2f)
  fun schedaDelLuogoAlDuecento() {
    assumeTrue(dir != null)
    card(dark = false, "luogo-200-chiaro")
  }

  @Test @Config(fontScale = 2f)
  fun schedaDelLuogoAlDuecentoScuro() {
    assumeTrue(dir != null)
    card(dark = true, "luogo-200-scuro")
  }

  private fun credits(name: String) {
    show(dark = false) { FluidMap(FluidMapState(FluidMapCamera(santaCroce, 14.0)), Modifier.fillMaxSize()) }
    shot(name)
  }

  @Test @Config(fontScale = 1.3f)
  fun creditiAlCentotrenta() {
    assumeTrue(dir != null)
    credits("crediti-130-chiaro")
  }

  @Test @Config(fontScale = 2f)
  fun creditiAlDuecento() {
    assumeTrue(dir != null)
    credits("crediti-200-chiaro")
  }
}

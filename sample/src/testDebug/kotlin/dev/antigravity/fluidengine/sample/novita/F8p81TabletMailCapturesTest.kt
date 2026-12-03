package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.81 · Le catture al PC della scena «Posta su tablet» di «Elementi nuovi», com'è nella galleria: il Tab S9 in
 * orizzontale (1205 × 753 dp, hdpi), la barra aperta, a metà del passaggio, ripiegata col messaggio accanto, aperta a mano
 * sopra la pagina; in chiaro, in scuro e col testo al 200%; e il telefono, dove resta la pillola. Le immagini vanno in
 * `build/reports/f8-81/catture/`. Non giudicano niente da sole: sono per gli occhi di Alessio (le prove sono in
 * `F8p81NavigationSidebarTest`).
 */
// F8.53: la scena e le parole dell'engine in italiano.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1205dp-h753dp-land-hdpi")
class F8p81TabletMailCapturesTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out = File("build/reports/f8-81/catture")

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    out.mkdirs()
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun open(theme: ThemeMode = ThemeMode.LIGHT, fontScale: Float = 1f) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = theme) }) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
          NewElementsPageAt(onBack = {}, initial = "posta-su-tablet")
        }
      }
    }
    advance(1200)
  }

  private fun shot(name: String) {
    val decor = compose.activity.window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    compose.runOnIdle {
      PixelCopy.request(compose.activity.window, android.graphics.Rect(0, 0, decor.width, decor.height), bitmap, { result ->
        assertEquals(PixelCopy.SUCCESS, result)
      }, Handler(Looper.getMainLooper()))
    }
    File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bitmap.recycle()
  }

  /** Aperta, a metà del passaggio (130 ms dopo il tocco), ripiegata, aperta a mano sopra la pagina. */
  private fun states(prefix: String) {
    shot("$prefix-1-aperta")
    compose.onNodeWithText("Invito a cena").performClick()
    advance(130)
    shot("$prefix-2-a-meta")
    advance(1200)
    shot("$prefix-3-ripiegata")
    compose.onNodeWithTag("fluid-sidebar-toggle").performClick()
    advance(1200)
    shot("$prefix-4-aperta-a-mano")
  }

  @Test fun `tablet in chiaro`() {
    open()
    states("tablet-chiaro")
  }

  @Test fun `tablet in scuro`() {
    open(ThemeMode.DARK)
    states("tablet-scuro")
  }

  @Test fun `tablet col testo al 200 per cento`() {
    open(fontScale = 2f)
    states("tablet-testo-200")
  }

  @Test @Config(qualifiers = "it-w411dp-h891dp-port-xhdpi")
  fun `telefono, la pillola di sempre`() {
    open()
    shot("telefono-pillola")
  }
}

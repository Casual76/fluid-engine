package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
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

/**
 * F9.12 · Le scene dei modelli di Aria in formato telefono (412 × 915 dp, xhdpi, barre di sistema da 24 dp), in chiaro e in
 * scuro, toccate come col dito: lo stile, il foglio di «Conversare», un modello scelto a mano che fa «Su misura», la scelta
 * guidata coi due passi, il consiglio in chat e il foglio che apre. I PNG vanno in `build/reports/f9-12/dopo/` (o nella
 * cartella di `F9P12_TAVOLE`), per le tavole del rapporto.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h915dp-port-xhdpi")
class F9p12ModelsUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out = File(System.getenv("F9P12_TAVOLE") ?: "build/reports/f9-12/dopo")
  private var dark by mutableStateOf(false)
  private var epoch by mutableStateOf(0)
  private var root: View? = null

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
    out.mkdirs()
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun insets() {
    compose.runOnUiThread {
      val bars = WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 48, 0, 0))
        .setVisible(WindowInsetsCompat.Type.statusBars(), true)
        .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 48))
        .setVisible(WindowInsetsCompat.Type.navigationBars(), true)
        .build()
      root?.let { ViewCompat.dispatchApplyWindowInsets(it, bars) }
    }
  }

  private fun shot(name: String) {
    val window = compose.activity.window
    val decor = window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    try {
      var status = PixelCopy.ERROR_UNKNOWN
      compose.runOnIdle {
        PixelCopy.request(window, android.graphics.Rect(0, 0, decor.width, decor.height), bitmap, { status = it }, Handler(Looper.getMainLooper()))
      }
      shadowOf(Looper.getMainLooper()).idle()
      assertEquals(PixelCopy.SUCCESS, status)
      File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    } finally {
      bitmap.recycle()
    }
  }

  /** Monta [content] con l'host dei modali alla radice, come la galleria; [dark] cambia il tema senza smontare. */
  private fun mount(content: @Composable () -> Unit) {
    compose.setContent {
      val settings = remember(dark) { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) }
      FluidTheme(settings) {
        root = LocalView.current
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            key(epoch) { content() }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(400)
    insets()
    advance(1200)
  }

  /**
   * Lo stesso passo in chiaro e in scuro: [steps] porta la scena dove va fotografata. Per lo scuro la scena rinasce da capo
   * ([epoch]) e i passi si rifanno.
   */
  private fun both(name: String, content: @Composable () -> Unit, steps: () -> Unit = {}) {
    mount(content)
    steps()
    advance(1800)
    shot("$name-chiaro")
    compose.runOnIdle {
      dark = true
      epoch++
    }
    advance(400)
    insets()
    advance(1200)
    steps()
    advance(1800)
    shot("$name-scuro")
  }

  private fun seen(text: String, substring: Boolean = false) {
    // Le intestazioni dei gruppi l'engine le scrive in maiuscolo: il confronto non guarda le maiuscole.
    assertTrue("manca «$text»", compose.onAllNodesWithText(text, substring = substring, ignoreCase = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
  }

  private fun tap(text: String) {
    seen(text)
    compose.onAllNodesWithText(text, useUnmergedTree = true)[0].performClick()
    Snapshot.sendApplyNotifications()
    advance(1600)
  }

  @Config(qualifiers = "it-rIT-w412dp-h1500dp-port-xhdpi")
  @Test fun impostazioni() = both("1-impostazioni", { F9p12SettingsScene {} }) {
    seen("Cosa usa ogni compito")
    seen("Equilibrata")
    seen("Gratis · oggi 12 di 1000", substring = true)
  }

  @Test fun foglioConversare() = both("2-foglio-conversare", { F9p12SettingsScene {} }) { tap("Conversare") }

  @Config(qualifiers = "it-rIT-w412dp-h1500dp-port-xhdpi")
  @Test fun suMisura() = both("3-su-misura", { F9p12SettingsScene {} }) {
    tap("Conversare")
    tap("GPT-OSS 120B")
    advance(800)
    seen("Su misura")
  }

  @Test fun svelta() = both("4-svelta", { F9p12SettingsScene {} }) {
    tap("Svelta")
    seen("GPT-OSS 20B", substring = true)
  }

  @Test fun guida() = both("5-guida", { F9p12GuideScene {} })

  @Test fun guidaRiepilogo() = both("6-guida-riepilogo", { F9p12GuideScene {} }) {
    tap("Accurata")
    tap("Continua")
    seen("I modelli di Aria")
  }

  @Test fun chat() = both("7-chat-consiglio", { F9p12ChatScene {} }) {
    compose.onNodeWithTag(F9p12Tags.Tip, useUnmergedTree = true).assertIsDisplayed()
    seen("Gratuiti a rotazione")
  }

  @Test fun chatScegli() = both("8-chat-scegli", { F9p12ChatScene {} }) { tap("Scegli") }
}

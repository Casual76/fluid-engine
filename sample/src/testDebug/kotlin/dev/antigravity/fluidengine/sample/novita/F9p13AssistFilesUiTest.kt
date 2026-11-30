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
 * F9.13, pezzo 8 · Le scene del file ad Aria in formato telefono (412 × 915 dp, xhdpi), in chiaro e in scuro, con le
 * catture in `sample/build/f9p13-pixels/`: il campo con la pillola delle pagine e «Cosa vede Aria», la proposta del cambio
 * di modello (dal visore senza il nome, in PampAI col nome), l'avviso degli strumenti.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h915dp-port-xhdpi")
class F9p13AssistFilesUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out = File(System.getenv("F9P13_TAVOLE") ?: "build/f9p13-pixels")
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

  @Test fun fileAdAria() = both("1-file-ad-aria", { F9p13Section.scenes[0].content {} }) {
    seen("Cosa vede Aria")
    seen("Pagine 1–40", substring = true)
    seen("Chiedi: quando scade la disdetta?")
  }

  @Test fun cambioModello() = both("2-cambio-modello", { F9p13Section.scenes[1].content {} }) {
    seen("Il modello scelto adesso in PampAI non legge questo file così com'è")
    seen("GPT-OSS 120B non legge questo PDF così com'è")
    seen("Torna a Gemini 3 Flash")
    seen("Accendi gli strumenti")
  }

  @Test fun strumentiAccesi() = both("3-strumenti-accesi", { F9p13Section.scenes[1].content {} }) {
    tap("Accendi gli strumenti")
    seen("Gli strumenti sono accesi", substring = true)
  }
}

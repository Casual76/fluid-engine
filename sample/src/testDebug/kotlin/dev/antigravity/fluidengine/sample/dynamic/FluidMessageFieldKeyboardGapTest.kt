package dev.antigravity.fluidengine.sample.dynamic

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.aiui.aria.FluidAskAria
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaHome
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaState
import dev.antigravity.fluidengine.aiui.aria.rememberFluidAskAriaState
import dev.antigravity.fluidengine.aiui.chat.FluidComposerAction
import dev.antigravity.fluidengine.aiui.chat.FluidComposerState
import dev.antigravity.fluidengine.aiui.chat.fluidAssistantField
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidBarMinimizeBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F9.16c, la scelta di Alessio del 30 novembre 2026: **il campo dei messaggi sta a 8 dp dalla tastiera**, come il campo
 * di «Chiedi ad Aria». Vale per il campo «Messaggio» della barra (`FluidSearchSpec.message`) e per il composer di PampAI
 * (`fluidAssistantField` di `engine-ai-ui`), che le app ereditano. La ricerca e la nota restano com'erano: lo dice la
 * regola pura, provata in `engine-ui` (`FluidSearchListRoomTest`).
 *
 * Gli 8 dp si misurano **dal vetro**. Sulla base queste prove hanno trovato 2 dp, non i 4 che si credevano: la barra
 * tiene la sua riga a 4 dp dalla tastiera, ma il campo aperto è alto 52 dp e sborda di 2 dalla riga da 48.
 *
 * La tastiera è un inserto `ime` mandato alla vista di Compose, come lo manda il sistema. Il bordo basso del vetro è il
 * bordo basso dell'editor più il suo margine (14,5 dp: la riga di 23 dp al centro del campo da 52, F8.34).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xhdpi")
class FluidMessageFieldKeyboardGapTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var root: View
  private val keyboard = 300.dp
  private val editorInset = 14.5.dp

  private fun chat(dark: Boolean = false, search: @Composable () -> FluidSearchSpec) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) }, systemBars = false) {
        // Movimento ridotto: la quota della tastiera arriva al suo posto senza molla.
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          root = LocalView.current
          Box(Modifier.fillMaxSize()) {
            FluidScreen(title = "Aria", barMinimize = FluidBarMinimizeBehavior.Never, search = search()) {
              items(8) { index -> Text("Messaggio $index") }
            }
            KeyboardBox(dark)
          }
        }
      }
    }
    compose.waitForIdle()
    sendKeyboard()
    compose.waitForIdle()
  }

  /** La tastiera finta, per le catture: un riquadro grigio alto quanto l'inserto. */
  @Composable
  private fun androidx.compose.foundation.layout.BoxScope.KeyboardBox(dark: Boolean) {
    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(keyboard).background(if (dark) Color(0xFF1B1D24) else Color(0xFFDDE1EA)))
  }

  private fun sendKeyboard() {
    compose.runOnUiThread {
      val px = (keyboard.value * root.resources.displayMetrics.density).toInt()
      val insets = WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, px))
        .setVisible(WindowInsetsCompat.Type.ime(), true)
        .build()
      ViewCompat.dispatchApplyWindowInsets(root, insets)
    }
  }

  /** Quanto resta fra il bordo basso del vetro del campo e il bordo alto della tastiera. */
  private fun gap(): Dp {
    val editor = compose.onNode(hasSetTextAction()).getUnclippedBoundsInRoot()
    val screen = compose.onRoot().getUnclippedBoundsInRoot()
    return (screen.bottom - keyboard) - (editor.bottom + editorInset)
  }

  @Composable
  private fun assistant(text: String = ""): FluidSearchSpec = fluidAssistantField(
    remember { FluidComposerState(text) }, FluidComposerAction.Send, onSend = {}, onAdd = {}, halo = false, active = true, onActiveChange = {},
  )

  @Test fun `il campo Messaggio sta a 8 dp dalla tastiera`() {
    chat { FluidSearchSpec.message("Ci vediamo alle otto", {}, onSend = {}, active = true, onActiveChange = {}) }
    assertEquals(8f, gap().value, 0.5f)
  }

  @Test fun `il composer di PampAI sta a 8 dp dalla tastiera`() {
    chat { assistant() }
    assertEquals(8f, gap().value, 0.5f)
  }

  // ---- le catture per la tavola di «Invia» e della tastiera --------------------------------------------------------

  /**
   * Il composer di PampAI con del testo (c'è «Invia») sopra la tastiera, in chiaro e in scuro. Non affermano niente: il
   * nome del file porta la distanza misurata, così la stessa prova sulla base dà il «prima».
   */
  @Test fun `la cattura del composer di PampAI sopra la tastiera in chiaro`() = chatCapture(dark = false)

  @Test fun `la cattura del composer di PampAI sopra la tastiera in scuro`() = chatCapture(dark = true)

  private fun chatCapture(dark: Boolean) {
    chat(dark) { assistant("Che cosa manca per il trasloco?") }
    save("campo-messaggi-${gap().value.roundToInt()}dp-${if (dark) "scuro" else "chiaro"}") { compose.waitForIdle() }
  }

  /**
   * Il campo di «Chiedi ad Aria» con del testo (c'è «Invia») sopra la tastiera. Con «Riduci movimento» la goccia ha un
   * vetro suo: senza il contenitore fuso qui il vetro vero si disegna, e il vetro tinto di «Invia» si vede (nelle catture
   * di `F9p16AskAriaUiTest`, che rifiuta gli shader, cade sul colore pieno). Sul codice di prima la stessa prova dà il
   * disco pieno. L'orologio è a mano: la Perla chiede fotogrammi, e `waitForIdle` da solo non tornerebbe.
   */
  @Test fun `la cattura del campo di Aria con Invia in chiaro`() = ariaCapture(dark = false)

  @Test fun `la cattura del campo di Aria con Invia in scuro`() = ariaCapture(dark = true)

  private fun frames(count: Int) = repeat(count) {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    compose.waitForIdle()
  }

  private fun ariaCapture(dark: Boolean) {
    compose.mainClock.autoAdvance = false
    lateinit var aria: FluidAskAriaState
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) }, systemBars = false) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          root = LocalView.current
          aria = rememberFluidAskAriaState()
          Box(Modifier.fillMaxSize()) {
            FluidScreen(
              title = "Matematica", barMinimize = FluidBarMinimizeBehavior.Never, actions = { FluidAskAriaHome(aria) },
              overlay = { glass -> FluidAskAria(state = aria, turn = null, backdrop = glass, onSend = {}, onAdd = {}, onVoice = {}) },
            ) {
              items(8) { index -> Text("Voto $index") }
            }
            KeyboardBox(dark)
          }
        }
      }
    }
    frames(30)
    compose.runOnUiThread {
      aria.openField()
      aria.draft = "Perché questo voto"
    }
    frames(60)
    // Aprire il campo ridistribuisce gli inserti veri della finestra (zero): la tastiera finta va mandata dopo.
    sendKeyboard()
    frames(60)
    save("aria-invia-${if (dark) "scuro" else "chiaro"}") { frames(4) }
  }

  /** Due copie: il primo disegno di un vetro può uscire senza cattura (vedi `F9p16AskAriaUiTest.shot`). */
  private fun save(name: String, between: () -> Unit) {
    val window = compose.activity.window
    val decor = window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    try {
      repeat(2) {
        var status = PixelCopy.ERROR_UNKNOWN
        compose.runOnUiThread {
          PixelCopy.request(window, android.graphics.Rect(0, 0, decor.width, decor.height), bitmap, { status = it }, Handler(Looper.getMainLooper()))
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(PixelCopy.SUCCESS, status)
        between()
      }
      val out = File("build/f9p16c-pixels").apply { mkdirs() }
      File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    } finally {
      bitmap.recycle()
    }
  }
}

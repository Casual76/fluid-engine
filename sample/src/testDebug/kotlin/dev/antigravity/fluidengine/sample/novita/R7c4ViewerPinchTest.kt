package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.graphics.Paint
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.aiui.aria.FluidAriaState
import dev.antigravity.fluidengine.aiui.aria.FluidAskAria
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaHomeMark
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaStage
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaState
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaTurn
import dev.antigravity.fluidengine.aiui.aria.rememberFluidAskAriaState
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarScope
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPresentation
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
 * R7-C4 (review R7, W4 5) · Il pizzico sul file non rimpicciolisce Aria. Prima il rilevatore del visore guardava solo il
 * primo dito: un dito fermo, il secondo che allarga per ingrandire la foto, poi il primo che si alza era un «tocco», e Aria
 * tornava alla goccia mentre si stava usando il file. Ora un gesto con più dita è un uso del file, come lo scorrimento:
 * Aria resta aperta e le barre restano. Il tocco di un dito solo la chiude come sempre.
 *
 * Lo stesso visore di `F9p16d2ViewerScrollTest` (la foto a tutto schermo e nel foglio, 412 × 915 dp, xhdpi).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h915dp-port-xhdpi")
class R7c4ViewerPinchTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var aria: FluidAskAriaState
  private var root: View? = null
  private var turn by mutableStateOf<FluidAskAriaTurn?>(null)
  private var shown by mutableStateOf(true)
  private var backs = 0
  private var dismissed = 0

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      compose.waitForIdle()
    }
  }

  /** La barra di stato e quella di sistema da 24 dp (aprire il campo le azzera in Robolectric: vanno rimesse). */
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
    advance(600)
  }

  /** Sei pagine bianche con le righe, come il PDF finto di `F9p17AriaViewerBoardsTest`. */
  private class PaperPages : FluidPageSource {
    override val count = 6

    override suspend fun size(index: Int) = IntSize(595, 842)

    override suspend fun render(index: Int, target: IntSize): ImageBitmap {
      val bitmap = Bitmap.createBitmap(target.width, target.height, Bitmap.Config.ARGB_8888)
      val canvas = android.graphics.Canvas(bitmap)
      canvas.drawColor(android.graphics.Color.WHITE)
      val soft = Paint().apply { color = android.graphics.Color.rgb(176, 181, 194) }
      var y = target.height * 0.12f
      while (y < target.height * 0.9f) {
        canvas.drawRect(target.width * 0.1f, y, target.width * 0.9f, y + target.height * 0.009f, soft)
        y += target.height * 0.028f
      }
      return bitmap.asImageBitmap()
    }
  }

  private fun mount(sheet: Boolean, start: Int) {
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = ThemeMode.LIGHT)) {
        root = LocalView.current
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize().testTag("schermo")) {
            Box(Modifier.fillMaxSize().background(Color(0xFFEFEFF4)))
            BackHandler { backs++ }
            val state = rememberFluidAskAriaState()
            aria = state
            val paper = remember { FluidViewerContent.Pages(PaperPages()) }
            val photo = remember { FluidViewerContent.Image(1.5f) { Box(Modifier.fillMaxSize().background(Color.DarkGray)) } }
            val content: (Int) -> FluidViewerContent = { if (it == 0) photo else paper }
            val toolbar: FluidToolbarScope.(Int) -> Unit = {
              item("aria", "Chiedi ad Aria", onClick = { state.onHome() }) { FluidAskAriaHomeMark(state, announce = false) }
            }
            val overlay: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.BoxScope.(
              dev.antigravity.fluidengine.ui.fluid.GlassBackdropState,
            ) -> Unit = { glass ->
              FluidAskAria(
                state = state, turn = turn, backdrop = glass,
                onSend = { request -> turn = FluidAskAriaTurn(request.id, request.text, FluidAriaState.Thinking, status = "Sto pensando…") },
              )
            }
            if (shown) {
              if (sheet) {
                FluidFileViewer(2, initial = start, content = content, toolbar = toolbar, onBack = { backs++ },
                  onDismissRequest = { dismissed++; shown = false }, presentation = FluidViewerPresentation.Sheet, overlay = overlay)
              } else {
                FluidFileViewer(2, initial = start, content = content, toolbar = toolbar, onBack = { backs++ }, overlay = overlay)
              }
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(400)
    insets()
    advance(1500)
  }

  /** Aria chiamata dal suo tasto nella barra del visore: il campo. Poi giù la tastiera, come chi legge il file. */
  private fun call() {
    compose.onAllNodesWithContentDescription("Chiedi ad Aria").onFirst().performClick()
    advance(900)
    assertEquals(FluidAskAriaStage.Field, aria.stage)
    insets()
    advance(900)
  }

  /** Le barre del visore sono in vista: il tasto di Aria, nella barra, c'è. */
  private fun bars(): Boolean = compose.onAllNodesWithContentDescription("Chiedi ad Aria").fetchSemanticsNodes().isNotEmpty()

  private val density: Float get() = compose.activity.resources.displayMetrics.density

  /** Un dito fermo, il secondo che si allontana (ingrandisce), poi si alza il primo e dopo il secondo. */
  private fun pinch(firstUpFirst: Boolean = true) {
    val w = compose.activity.window.decorView.width.toFloat()
    val y = 450f * density
    val finger = compose.onRoot()
    finger.performTouchInput { down(0, Offset(w * 0.45f, y)) }
    advance(16)
    finger.performTouchInput { down(1, Offset(w * 0.55f, y)) }
    advance(16)
    repeat(10) {
      finger.performTouchInput { moveBy(1, Offset(w * 0.03f, 0f), 16) }
      advance(16)
    }
    if (firstUpFirst) {
      finger.performTouchInput { up(0) }
      advance(32)
      finger.performTouchInput { up(1) }
    } else {
      finger.performTouchInput { up(1) }
      advance(32)
      finger.performTouchInput { up(0) }
    }
    advance(1200)
  }

  @Test fun `a tutto schermo il pizzico sulla foto lascia Aria aperta e il tocco la chiude`() {
    mount(sheet = false, start = 0)
    call()
    pinch(firstUpFirst = true)
    assertTrue("ingrandendo la foto Aria resta aperta", aria.isOpen)
    assertTrue("e le barre restano", bars())
    assertEquals("e il visore non si chiude", 0, backs)
    // Anche alzando prima il secondo dito.
    pinch(firstUpFirst = false)
    assertTrue(aria.isOpen)
    // Il tocco di un dito solo la chiude, come prima, e non nasconde le barre.
    compose.onRoot().performTouchInput { down(Offset(width / 2f, 300f * density)); up() }
    advance(1200)
    assertFalse("toccato il file, Aria rientra", aria.isOpen)
    assertTrue("le barre restano", bars())
  }

  @Test fun `nel foglio il pizzico sulla foto lascia Aria aperta e il foglio non si chiude`() {
    mount(sheet = true, start = 0)
    call()
    pinch(firstUpFirst = true)
    assertTrue("ingrandendo la foto Aria resta aperta", aria.isOpen)
    assertEquals("il foglio non si chiude", 0, dismissed)
  }
}

@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidContextMenuController
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenuAnchor
import dev.antigravity.fluidengine.ui.fluid.fluidLiftedFrame
import dev.antigravity.fluidengine.ui.fluid.rememberFluidContextMenu
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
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
 * R39 · N-E3 (dalla revisione P-86 di PampAI). Nell'anteprima sollevata della pressione lunga la punta della codina della
 * domanda (P-83, 1 × 4 dp oltre l'angolo della bolla) spariva: la card ritagliava l'immagine registrata ai limiti del nodo.
 *
 * Qui un contenuto finto che sporge come la codina: un segno magenta che esce di 1 dp dal bordo destro e di 4 dp da quello
 * basso. A riposo si vede tutto; sollevato, la parte fuori dal nodo deve vedersi ancora, accanto alla card, e la cornice
 * della card (il vetro) resta quella di sempre ([fluidLiftedFrame] del nodo). Sulla base `2f13ea06d` fuori dalla cornice
 * non c'era niente.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-xhdpi")
class R39NE3MenuPreviewTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val mark = Color(0xFFE0115F)
  private lateinit var menu: FluidContextMenuController

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun step(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  /** L'elemento in basso, cosi' il menu si apre sopra di lui e non copre la punta. */
  private fun show() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }, systemBars = false) {
        val modals = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
          Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
              Spacer(Modifier.weight(1f))
              // La forma della bolla della domanda (`TailShape`): angoli larghi, quello della codina da 6 dp. Con la forma di serie
              // (22 dp) l'angolo arrotondato della card taglierebbe anche il pezzo del segno dentro il nodo, ed e' giusto cosi':
              // e' il ritaglio che arrotonda gli angoli di una riga (il limite scritto di N-E3).
              menu = rememberFluidContextMenu(
                actions = { listOf(FluidContextAction("Copia") {}, FluidContextAction("Rispondi") {}) },
                previewShape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 6.dp, bottomStart = 18.dp),
              )
              Box(
                Modifier
                  .padding(start = 120.dp, bottom = 96.dp)
                  .size(200.dp, 80.dp)
                  .fluidContextMenuAnchor(menu)
                  .pointerInput(menu) { detectTapGestures(onLongPress = { menu.open() }) }
                  .testTag("bolla")
                  .drawBehind {
                    drawRect(Color(0xFF8E8E93))
                    // La «codina»: dentro il nodo un pezzo, fuori 1 dp a destra e 4 dp sotto.
                    val dp = density
                    drawRect(mark, topLeft = Offset(size.width - 20f * dp, size.height - 6f * dp), size = Size(21f * dp, 10f * dp))
                  },
              )
            }
            FluidGlassModalHost(modals, backdrop = null)
          }
        }
      }
    }
    step(400)
  }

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

  private fun Bitmap.isMark(x: Int, y: Int): Boolean {
    val c = Color(getPixel(x, y))
    return abs(c.red - mark.red) < 0.1f && abs(c.green - mark.green) < 0.1f && abs(c.blue - mark.blue) < 0.1f
  }

  /** I pixel del segno fuori da [frame] (in pixel della finestra), e quelli dentro. */
  private fun Bitmap.marks(frame: Rect): Pair<Int, Int> {
    var outside = 0
    var inside = 0
    for (y in 0 until height) for (x in 0 until width) {
      if (!isMark(x, y)) continue
      if (frame.contains(Offset(x + 0.5f, y + 0.5f))) inside++ else outside++
    }
    return outside to inside
  }

  /** Il nodo in pixel della finestra, come la copia di PixelCopy. */
  private fun bounds(): Rect = compose.onNodeWithTag("bolla").fetchSemanticsNode().boundsInWindow

  private fun boundsInRoot(): Rect = compose.onNodeWithTag("bolla").fetchSemanticsNode().boundsInRoot

  private fun checkLifted(how: String) {
    val node = bounds()
    val frame = fluidLiftedFrame(node)
    val (outside, inside) = window().marks(frame)
    // Fuori dalla cornice: la punta sotto (21 x 4 dp) e il filo a destra (1 x 6 dp), alla scala della card (1,03).
    assertTrue("$how: la punta che sporge si vede accanto alla card sollevata ($outside px fuori, $inside dentro)", outside > 150)
    assertTrue("$how: il pezzo dentro il nodo resta nella card ($inside px)", inside > 300)
  }

  @Test fun `a riposo la punta che sporge si vede`() {
    show()
    val node = bounds()
    val (outside, inside) = window().marks(node)
    assertTrue("a riposo la punta fuori dal nodo si vede ($outside px)", outside > 200)
    assertTrue("e il pezzo dentro ($inside px)", inside > 300)
  }

  /**
   * Il menu aperto senza dito: in Robolectric le voci arrivano dopo il primo secondo (gia' sulla base `2f13ea06d`), e
   * l'ancora registra la sua faccia al primo disegno dopo il sollevamento. Si disegna la finestra a ogni passo, come fa il
   * telefono a ogni fotogramma, finche' il menu c'e'.
   */
  private fun waitForMenu() {
    var waited = 0
    while (compose.onAllNodesWithText("Copia").fetchSemanticsNodes().isEmpty()) {
      assertTrue("il menu compare entro 4 s", waited < 4000)
      window()
      step(100)
      waited += 100
    }
  }

  @Test fun `sollevata dalla pressione lunga, la punta che sporge non si perde`() {
    show()
    compose.onRoot().performTouchInput { down(boundsInRoot().center) }
    step(160)
    // Il telefono disegna a ogni fotogramma, e l'ancora registra la sua faccia mentre il dito e' giu'. Robolectric disegna
    // solo quando si copia la finestra: senza questa copia la card sollevata resterebbe vuota (anche sulla base).
    window()
    step(640)
    assertTrue("il menu e' aperto", compose.runOnIdle { menu.isOpen })
    compose.onRoot().performTouchInput { up() }
    step(1200)
    checkLifted("pressione lunga")
  }

  @Test fun `sollevata da un'apertura senza dito, la punta che sporge non si perde`() {
    show()
    compose.runOnIdle { assertTrue(menu.open()) }
    waitForMenu()
    step(1200)
    checkLifted("apertura senza dito")
  }
}

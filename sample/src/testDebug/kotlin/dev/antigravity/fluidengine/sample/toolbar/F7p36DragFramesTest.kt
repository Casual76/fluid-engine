@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.toolbar

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.ZoomDemo
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButtonCore
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidPressFeedback
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.icons.ArrowBackIosNew
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidPressState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import org.junit.After
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * M2 · Le tavole del trascinamento, fotogramma per fotogramma a ~30 fps (un fotogramma salvato ogni due da 16 ms), in chiaro
 * e in scuro, col vetro vero (verdetti degli shader accettati) e il dito vero: la stessa prova gira sulla base (le tavole
 * «prima») e sulla correzione (le tavole «dopo»). Non controlla niente: salva i PNG in `build/reports/m2/<scena>-<tema>/`.
 *
 *  - `gruppo`: la barra della scena «Zoom», «Sposta» tenuto e tirato giù di 40 dp in 128 ms, fermo, rilasciato (il video
 *    di Alessio, f0168–f0179);
 *  - `foglio`: il foglio del visore, la X («Chiudi») tenuta e tirata giù di 120 dp (F8.27);
 *  - `tondo`: un tondo di vetro da solo (46 dp) tenuto e tirato di lato di 100 dp.
 *
 * Gira solo con `GLASS_M2_FRAMES` nell'ambiente (`$env:GLASS_M2_FRAMES='1'`): ogni PixelCopy della finestra costa qualche
 * secondo in Robolectric, e le sei scene insieme 15–30 minuti, troppi per il lotto.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class F7p36DragFramesTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View

  @Before fun start() {
    Assume.assumeTrue("le tavole solo con GLASS_M2_FRAMES", System.getenv("GLASS_M2_FRAMES") != null)
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeBy(16)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun frames(count: Int) = repeat(count) { frame() }

  private fun dp(value: Float) = value * view.resources.displayMetrics.density

  private var shot = 0

  /**
   * La finestra com'è adesso, ritagliata. PixelCopy due volte solo alla prima cattura di una scena (la prima può essere
   * quella dell'attesa della memoria), poi una: ogni copia costa qualche secondo in Robolectric.
   */
  private fun capture(folder: File, crop: Rect) {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    repeat(if (shot == 0) 2 else 1) {
      compose.runOnUiThread { PixelCopy.request(window, image, { }, Handler(Looper.getMainLooper())) }
      shadowOf(Looper.getMainLooper()).idle()
    }
    val left = crop.left.toInt().coerceIn(0, image.width - 1)
    val top = crop.top.toInt().coerceIn(0, image.height - 1)
    val width = crop.width.toInt().coerceAtMost(image.width - left)
    val height = crop.height.toInt().coerceAtMost(image.height - top)
    val part = Bitmap.createBitmap(image, left, top, width, height)
    File(folder, "f%03d.png".format(shot++)).outputStream().use { part.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  private fun folder(scene: String, dark: Boolean): File {
    shot = 0
    return File("build/reports/m2/$scene-${if (dark) "scuro" else "chiaro"}").apply {
      deleteRecursively()
      mkdirs()
    }
  }

  private fun settings(dark: Boolean) = EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT)

  private fun target(label: String, ancestor: SemanticsMatcher? = null): Rect {
    val matcher = if (ancestor == null) hasContentDescription(label) else hasContentDescription(label) and hasAnyAncestor(ancestor)
    return compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes()
      .filter { it.boundsInRoot.width > 0f }.maxBy { it.boundsInRoot.width }.boundsInRoot
  }

  /**
   * Il gesto, coi fotogrammi salvati: [before] fotogrammi prima, giù, [steps] fotogrammi da quattro eventi di [step] ogni
   * 4 ms, [hold] fermo, su, [after] dopo. [down], [move] e [up] sono il dito.
   */
  private fun record(
    folder: File, crop: Rect, step: Offset, steps: Int, hold: Int, after: Int,
    down: () -> Unit, move: (Offset) -> Unit, up: () -> Unit,
  ) {
    capture(folder, crop)
    frames(2)
    down()
    var k = 0
    fun tick() {
      frame()
      if (++k % 2 == 0) capture(folder, crop)
    }
    tick()
    repeat(steps) {
      move(step)
      tick()
    }
    repeat(hold) { tick() }
    up()
    repeat(after) { tick() }
  }

  private fun group(dark: Boolean) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { settings(dark) }) { ZoomDemo() }
    }
    compose.mainClock.autoAdvance = false
    frames(40)
    val start = target("Sposta").center
    var at = start
    record(folder("gruppo", dark), Rect(0f, 0f, view.width.toFloat(), dp(130f)), Offset(0f, dp(40f) / 32f), 8, 12, 24,
      down = { compose.onRoot().performTouchInput { down(start) } },
      move = { step ->
        compose.onRoot().performTouchInput { repeat(4) { moveBy(step, delayMillis = 4L) } }
        at += step * 4f
      },
      up = { compose.onRoot().performTouchInput { up() } },
    )
  }

  @Test fun gruppoChiaro() = group(dark = false)
  @Test fun gruppoScuro() = group(dark = true)

  private fun sheet(dark: Boolean) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { settings(dark) }) {
        val host = rememberFluidGlassModalHostState()
        val photo = remember { FluidViewerContent.Image(1.5f) { Box(Modifier.fillMaxSize().background(Color(0xFF3A6EA5))) } }
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            FluidFileViewer(count = 1, content = { photo }, onDismissRequest = {})
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    frames(150)
    val pane = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "File")
    val share = target("Chiudi", pane)
    val finger = MaterialFinger(view)
    var at = share.center
    record(folder("foglio", dark), Rect(0f, 0f, view.width.toFloat(), dp(420f)), Offset(0f, dp(120f) / 15f), 15, 10, 30,
      down = { finger.down(at) },
      move = { step ->
        at += step
        finger.move(at)
      },
      up = { finger.up(at) },
    )
  }

  @Test fun foglioChiaro() = sheet(dark = false)
  @Test fun foglioScuro() = sheet(dark = true)

  private fun round(dark: Boolean) {
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { settings(dark) }) {
        val page = rememberGlassBackdrop()
        Box(Modifier.fillMaxSize()) {
          Box(
            Modifier.fillMaxSize().glassBackdropSource(page).background(
              Brush.linearGradient(listOf(Color(0xFF3A7BD5), Color(0xFFF2994A), Color(0xFF16697A), Color(0xFFB66D9C))),
            ),
          )
          val state = rememberFluidPressState(FluidPressFeedback.ExpandRound)
          Box(Modifier.offset(120.dp, 300.dp)) {
            FluidGlassIconButtonCore(
              onClick = {}, modifier = Modifier.testTag("tondo"), backdrop = page, enabled = true, selected = false,
              shape = FluidCapsuleShape, onLongClick = null, size = FluidGlassSize.Regular, haptic = null,
              longClickHaptic = null, press = state, lens = 46.dp,
            ) { FluidIcon(FluidIcons.ArrowBackIosNew, "Indietro") }
          }
        }
      }
    }
    compose.mainClock.autoAdvance = false
    frames(40)
    record(folder("tondo", dark), Rect(dp(60f), dp(240f), dp(340f), dp(420f)), Offset(dp(100f) / 100f, 0f), 25, 12, 30,
      down = { compose.onNodeWithTag("tondo").performTouchInput { down(center) } },
      move = { step -> compose.onNodeWithTag("tondo").performTouchInput { repeat(4) { moveBy(step, delayMillis = 4L) } } },
      up = { compose.onNodeWithTag("tondo").performTouchInput { up() } },
    )
  }

  @Test fun tondoChiaro() = round(dark = false)
  @Test fun tondoScuro() = round(dark = true)
}

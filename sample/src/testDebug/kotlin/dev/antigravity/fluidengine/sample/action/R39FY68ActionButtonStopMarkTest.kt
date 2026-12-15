@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.action

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionGlyphContent
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionLook
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionPreset
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.antigravity.fluidengine.ui.fluid.action.rememberFluidActionPresentation
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · FY-68. Il segno di stop si **disegna**: al lavoro, col tasto interrompibile, dentro l'anello c'è un quadrato pieno
 * dell'inchiostro del tasto, al posto dell'icona e della percentuale; l'anello resta (è il riscontro del lavoro). Senza
 * stop il centro è quello di sempre. Si guardano i pixel di una faccia da 28 dp su fondo bianco, a 1 px per dp.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h480dp-mdpi")
class R39FY68ActionButtonStopMarkTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  /** Le due facce affiancate nella stessa scena: [stop] con il segno di stop, [plain] com'era. */
  private fun capture(preset: FluidActionPreset, state: FluidActionState): Pair<Bitmap, Bitmap> {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Row {
          for ((tag, stoppable) in listOf("stop" to true, "plain" to false)) {
            Box(Modifier.size(60.dp).background(Color.White).testTag(tag), contentAlignment = Alignment.Center) {
              val presentation = rememberFluidActionPresentation(preset, state, live = false)
              FluidActionGlyphContent(
                preset, state, presentation, FluidActionLook(28.dp, Color.Black, Color.Red, reducedMotion = true),
                stoppable = stoppable,
              )
            }
          }
        }
      }
    }
    repeat(8) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      Snapshot.sendApplyNotifications()
    }
    // `captureToImage` non gira sotto Robolectric: la finestra intera con `PixelCopy` (come F8p1MotionTest), ritagliata sui due nodi.
    val window = compose.activity.window
    val view = window.decorView
    val node = android.graphics.RenderNode("R39FY68")
    node.setPosition(0, 0, view.width, view.height)
    val canvas = node.beginRecording()
    try { view.draw(canvas) } finally { node.endRecording() }
    val full = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(window, full, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    fun crop(tag: String): Bitmap {
      val b = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow
      return Bitmap.createBitmap(full, b.left.toInt(), b.top.toInt(), b.width.toInt(), b.height.toInt())
    }
    return crop("stop") to crop("plain")
  }

  private fun red(image: Bitmap, x: Int, y: Int): Float = android.graphics.Color.red(image.getPixel(x, y)) / 255f

  /** Quanti pixel del quadrato centrale, di lato [side], sono scuri (inchiostro nero su bianco). */
  private fun darkInCenter(image: Bitmap, side: Int): Int {
    val x0 = (image.width - side) / 2
    val y0 = (image.height - side) / 2
    var dark = 0
    for (y in y0 until y0 + side) for (x in x0 until x0 + side) if (red(image, x, y) < 0.35f) dark++
    return dark
  }

  @Test fun `con lo stop il centro dell'anello e' un quadrato pieno d'inchiostro`() {
    val (image, _) = capture(FluidActionPreset.Save, FluidActionState.Working())
    // Il quadrato di stop e' ~0,42 della taglia dell'icona: 28 dp -> ~12 dp. Il centro di 8x8 e' tutto inchiostro.
    assertEquals("centro 8x8 pieno: ${darkInCenter(image, 8)}/64", 64, darkInCenter(image, 8))
    // E l'anello e' ancora li: fuori dal quadrato, a ~16 dp dal centro, c'e' inchiostro (la pista e' al 22%, piu' chiara).
    var ring = 0
    for (y in 0 until image.height) for (x in 0 until image.width) {
      val dx = x - image.width / 2f
      val dy = y - image.height / 2f
      val r = kotlin.math.sqrt(dx * dx + dy * dy)
      if (r in 15f..19f && red(image, x, y) < 0.9f) ring++
    }
    assertTrue("l'anello resta intorno allo stop: $ring pixel", ring > 40)
  }

  @Test fun `senza stop il centro non e' il quadrato pieno`() {
    val (stop, plain) = capture(FluidActionPreset.Save, FluidActionState.Working())
    assertTrue("l'icona del preset, non lo stop: ${darkInCenter(stop, 8)} contro ${darkInCenter(plain, 8)}",
      darkInCenter(plain, 8) < darkInCenter(stop, 8))
  }

  @Test fun `la percentuale di Scarica cede il posto allo stop quando c'e' onCancel`() {
    val (stop, plain) = capture(FluidActionPreset.Download, FluidActionState.Working(progress = { 0.42f }))
    assertEquals(64, darkInCenter(stop, 8))
    assertTrue("le cifre non coprono tutto il centro: ${darkInCenter(plain, 8)}", darkInCenter(plain, 8) < 64)
  }
}

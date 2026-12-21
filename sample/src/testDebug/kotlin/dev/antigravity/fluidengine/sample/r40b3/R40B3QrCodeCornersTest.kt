package dev.antigravity.fluidengine.sample.r40b3

import android.graphics.Color as AndroidColor
import android.graphics.Rect
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.share.FluidQrCode
import dev.antigravity.fluidengine.ui.fluid.share.FluidQrMatrix
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R40-B3 · ST-03 · `FluidQrCode`: angoli esterni leggermente arrotondati senza mai invadere la zona vuota obbligatoria
 * di 4 moduli attorno al pattern QR (ISO/IEC 18004).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h800dp-port-xhdpi")
class R40B3QrCodeCornersTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val backdropColor = Color(0xFF1A2B4C)
  private val backdropArgb = AndroidColor.rgb(0x1A, 0x2B, 0x4C)
  private val whiteArgb = AndroidColor.WHITE
  private val blackArgb = AndroidColor.BLACK

  /** Una matrice QR sintetica [size]×[size] con occhi pieni sugli angoli e una scacchiera interna. */
  private fun syntheticMatrix(size: Int): FluidQrMatrix {
    val dark = BooleanArray(size * size)
    fun fillFinder(ox: Int, oy: Int) {
      for (y in 0 until 7) for (x in 0 until 7) {
        val border = x == 0 || x == 6 || y == 0 || y == 6
        val core = x in 2..4 && y in 2..4
        dark[(oy + y) * size + (ox + x)] = border || core
      }
    }
    fillFinder(0, 0)
    fillFinder(size - 7, 0)
    fillFinder(0, size - 7)
    for (y in 8 until size - 8) for (x in 8 until size - 8) {
      dark[y * size + x] = (x + y) % 2 == 0
    }
    return FluidQrMatrix(size, dark)
  }

  private fun verifyQr(matrixSize: Int, boxSize: Dp) {
    val matrix = syntheticMatrix(matrixSize)
    lateinit var view: View
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }, systemBars = false) {
        Box(Modifier.fillMaxSize().background(backdropColor), contentAlignment = Alignment.Center) {
          FluidQrCode(
            matrix = matrix,
            contentDescription = "Codice QR",
            modifier = Modifier.size(boxSize).testTag("qr"),
            color = Color.Black,
            background = Color.White,
          )
        }
      }
    }
    compose.stepFrames(15)
    val bounds = compose.onNodeWithTag("qr").fetchSemanticsNode().boundsInWindow
    val rect = Rect(bounds.left.roundToInt(), bounds.top.roundToInt(), bounds.right.roundToInt(), bounds.bottom.roundToInt())
    val bmp = compose.captureWindow(view, rect)
    try {
      val side = minOf(bmp.width, bmp.height)
      assertTrue("QR visibile: ${bmp.width}x${bmp.height}", side >= 100)

      // 1. I quattro angoli estremi devono essere arrotondati (mostrano lo sfondo, NON bianco pieno).
      val corners = listOf(0 to 0, side - 1 to 0, 0 to side - 1, side - 1 to side - 1)
      for ((cx, cy) in corners) {
        val px = bmp.getPixel(cx, cy)
        assertNotEquals("angolo ($cx,$cy) ancora a spigolo vivo bianco!", whiteArgb, px)
        assertEquals("angolo ($cx,$cy) deve mostrare lo sfondo dietro", backdropArgb, px)
      }

      // 2. I 4 moduli di quiet zone attorno al pattern QR restano completamente bianchi e intatti.
      val quiet = 4
      val totalModules = matrixSize + quiet * 2
      val modulePx = side.toDouble() / totalModules
      val qStart = ceil(quiet * modulePx).toInt()
      val qEnd = floor((totalModules - quiet) * modulePx).toInt()
      // Bande ortogonali (sopra, sotto, sinistra, destra direttamente adiacenti ai moduli del QR).
      for (x in qStart until qEnd) {
        for (y in 0 until floor(quiet * modulePx).toInt()) {
          assertEquals("quiet zone sopra invasa a ($x,$y) (matrix=$matrixSize, side=$side)", whiteArgb, bmp.getPixel(x, y))
        }
        for (y in ceil((totalModules - quiet) * modulePx).toInt() until side) {
          assertEquals("quiet zone sotto invasa a ($x,$y) (matrix=$matrixSize, side=$side)", whiteArgb, bmp.getPixel(x, y))
        }
      }
      for (y in qStart until qEnd) {
        for (x in 0 until floor(quiet * modulePx).toInt()) {
          assertEquals("quiet zone sinistra invasa a ($x,$y) (matrix=$matrixSize, side=$side)", whiteArgb, bmp.getPixel(x, y))
        }
        for (x in ceil((totalModules - quiet) * modulePx).toInt() until side) {
          assertEquals("quiet zone destra invasa a ($x,$y) (matrix=$matrixSize, side=$side)", whiteArgb, bmp.getPixel(x, y))
        }
      }

      // 3. Anche in diagonale dagli occhi del QR (distanza <= 4 moduli), nessun pixel della quiet zone è tagliato.
      val cornerAnchors = listOf(
        quiet * modulePx to quiet * modulePx,
        (totalModules - quiet) * modulePx to quiet * modulePx,
        quiet * modulePx to (totalModules - quiet) * modulePx,
        (totalModules - quiet) * modulePx to (totalModules - quiet) * modulePx,
      )
      for ((ax, ay) in cornerAnchors) {
        val sx = if (ax < side / 2.0) -1.0 else 1.0
        val sy = if (ay < side / 2.0) -1.0 else 1.0
        // Punto a distanza esatta 4 moduli sulla diagonale esterna: deve restare bianco!
        val dx = (ax + sx * (quiet * modulePx / kotlin.math.sqrt(2.0))).roundToInt().coerceIn(0, side - 1)
        val dy = (ay + sy * (quiet * modulePx / kotlin.math.sqrt(2.0))).roundToInt().coerceIn(0, side - 1)
        assertTrue(hypot(dx - ax, dy - ay) <= quiet * modulePx + 1.0)
        assertEquals("quiet zone diagonale a 4 moduli invasa a ($dx,$dy)", whiteArgb, bmp.getPixel(dx, dy))
      }

      // 4. Il primo modulo scuro dell'occhio in alto a sinistra resta nero pieno.
      val darkX = ((quiet + 0.5) * modulePx).roundToInt()
      val darkY = ((quiet + 0.5) * modulePx).roundToInt()
      assertEquals("modulo scuro del finder intatto", blackArgb, bmp.getPixel(darkX, darkY))
    } finally {
      bmp.recycle()
    }
  }

  @Test fun standardQrHasRoundedCornersAndIntactFourModuleQuietZone() = verifyQr(matrixSize = 21, boxSize = 220.dp)

  @Test fun denseQrClampsCornerRadiusToKeepFourModuleQuietZoneIntact() = verifyQr(matrixSize = 57, boxSize = 200.dp)
}

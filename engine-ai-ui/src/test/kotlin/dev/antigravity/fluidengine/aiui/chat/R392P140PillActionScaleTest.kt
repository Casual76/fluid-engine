package dev.antigravity.fluidengine.aiui.chat

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.aria.FluidAriaState
import dev.antigravity.fluidengine.aiui.aria.FluidAskAria
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaHome
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaState
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaTags
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaTurn
import dev.antigravity.fluidengine.aiui.aria.fluidAskAriaPage
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import kotlin.math.ceil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39.2 · P-140 · Verifica che [FluidPillAction] e la capsula «PampAI» di [FluidAskAria] non
 * taglino il testo a 100%, 130% e 200% (italiano e tedesco finto lungo), restino alte 32 dp al
 * 100% e mantengano il bersaglio minimo di 48 dp.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h780dp-xhdpi")
class R392P140PillActionScaleTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun captureWindow(): Bitmap {
    val window = compose.activity.window
    val bitmap = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var status = -1
    compose.runOnUiThread {
      PixelCopy.request(window, bitmap, { status = it }, Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, status)
    return bitmap
  }

  /** Misura la fascia verticale disegnata della pillola sopra uno sfondo bianco puro. */
  private fun drawnPillVerticalRange(targetLeft: Int, targetTop: Int, targetRight: Int, targetBottom: Int): IntRange {
    val bitmap = captureWindow()
    try {
      var minY = Int.MAX_VALUE
      var maxY = Int.MIN_VALUE
      val xStart = targetLeft.coerceIn(0, bitmap.width - 1)
      val xEnd = (targetRight - 1).coerceIn(xStart, bitmap.width - 1)
      val yStart = targetTop.coerceIn(0, bitmap.height - 1)
      val yEnd = (targetBottom - 1).coerceIn(yStart, bitmap.height - 1)
      for (y in yStart..yEnd) {
        var rowHasPill = false
        for (x in xStart..xEnd) {
          val pixel = bitmap.getPixel(x, y)
          if (AndroidColor.red(pixel) < 252 || AndroidColor.green(pixel) < 252 || AndroidColor.blue(pixel) < 252) {
            rowHasPill = true
            break
          }
        }
        if (rowHasPill) {
          if (y < minY) minY = y
          if (y > maxY) maxY = y
        }
      }
      assertTrue("nessun pixel disegnato trovato nella pillola", minY <= maxY)
      return minY..maxY
    } finally {
      bitmap.recycle()
    }
  }

  private fun assertPillWhole(label: String, fontScale: Float, expectExact32At100: Boolean = false) {
    var densityPx = 0f
    compose.setContent {
      val base = LocalDensity.current
      densityPx = base.density
      CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
        FluidTheme(EngineSettings(), systemBars = false) {
          Box(
            modifier = Modifier.fillMaxSize().background(Color.White).padding(16.dp),
            contentAlignment = Alignment.TopStart,
          ) {
            Box(Modifier.width(320.dp)) {
              FluidPillAction(
                icon = FluidIcons.Refresh,
                label = label,
                onClick = {},
                modifier = Modifier.testTag("pill-target"),
              )
            }
          }
        }
      }
    }
    compose.waitForIdle()

    val targetNode = compose.onNodeWithTag("pill-target").fetchSemanticsNode()
    val targetBounds = targetNode.boundsInRoot
    val targetWindow = targetNode.boundsInWindow
    val minTargetPx = 48f * densityPx
    assertTrue(
      "bersaglio minimo 48 dp a fontScale=$fontScale: trovato ${targetBounds.height / densityPx} dp",
      targetBounds.height >= minTargetPx - 0.5f,
    )

    val textNode = compose.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode()
    val layouts = mutableListOf<TextLayoutResult>()
    compose.onNodeWithText(label, useUnmergedTree = true)
      .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    val layout = layouts.single()
    val textBounds = textNode.boundsInRoot
    val renderedTextHeight = layout.getLineBottom(layout.lineCount - 1) - layout.getLineTop(0)

    assertFalse(
      "testo tagliato in altezza (didOverflowHeight) per '$label' a fontScale=$fontScale",
      layout.didOverflowHeight,
    )
    assertFalse(
      "testo con puntini di troncamento per '$label' a fontScale=$fontScale",
      (0 until layout.lineCount).any { layout.isLineEllipsized(it) },
    )
    assertEquals(
      "tutti i caratteri devono essere impaginati per '$label' a fontScale=$fontScale",
      label.length,
      layout.getLineEnd(layout.lineCount - 1),
    )
    assertTrue(
      "altezza layout testo (${textBounds.height}px) minore del testo reso (${renderedTextHeight}px) per '$label' a fontScale=$fontScale",
      textBounds.height + 0.5f >= renderedTextHeight,
    )

    val pillY = drawnPillVerticalRange(
      targetWindow.left.toInt(),
      targetWindow.top.toInt(),
      ceil(targetWindow.right).toInt(),
      ceil(targetWindow.bottom).toInt(),
    )
    val pillHeightPx = (pillY.last - pillY.first + 1).toFloat()
    val textWindow = textNode.boundsInWindow

    if (expectExact32At100) {
      val expected32Px = 32f * densityPx
      assertTrue(
        "al 100% la pillola deve restare identica a 32 dp ($expected32Px px), trovati $pillHeightPx px",
        abs(pillHeightPx - expected32Px) <= 1.5f,
      )
      assertTrue(
        "al 100% il bersaglio resta 48 dp ($minTargetPx px), trovati ${targetBounds.height} px",
        abs(targetBounds.height - minTargetPx) <= 1f,
      )
    } else {
      assertTrue(
        "pillola ($pillHeightPx px) deve contenere interamente il testo ($renderedTextHeight px) con margine a fontScale=$fontScale",
        pillHeightPx >= renderedTextHeight + 4f * densityPx,
      )
    }
    assertTrue(
      "bordo alto pillola (${pillY.first}) deve stare sopra al testo (${textWindow.top}) a fontScale=$fontScale",
      pillY.first <= ceil(textWindow.top).toInt(),
    )
    assertTrue(
      "bordo basso pillola (${pillY.last}) deve stare sotto al testo (${textWindow.bottom}) a fontScale=$fontScale",
      pillY.last + 1 >= textWindow.bottom.toInt(),
    )
  }

  @Test fun `FluidPillAction al 100 per cento italiano resta alta esattamente 32 dp con bersaglio 48 dp`() {
    assertPillWhole("Riprova", fontScale = 1.0f, expectExact32At100 = true)
  }

  @Test fun `FluidPillAction al 130 per cento italiano mostra testo intero`() {
    assertPillWhole("Riprova", fontScale = 1.3f)
  }

  @Test fun `FluidPillAction al 200 per cento italiano non taglia le lettere`() {
    assertPillWhole("Riprova", fontScale = 2.0f)
  }

  @Test fun `FluidPillAction al 130 per cento tedesco finto lungo non taglia le lettere`() {
    assertPillWhole("Wiederholungsanforderungsbestätigung", fontScale = 1.3f)
  }

  @Test fun `FluidPillAction al 200 per cento tedesco finto lungo non taglia le lettere`() {
    assertPillWhole("Wiederholungsanforderungsbestätigung", fontScale = 2.0f)
  }

  private fun assertAskAriaPampaiChip(fontScale: Float, expectExact32At100: Boolean) {
    compose.mainClock.autoAdvance = false
    val ariaState = FluidAskAriaState()
    val doneTurn = FluidAskAriaTurn(
      id = "t1",
      question = "Domanda",
      state = FluidAriaState.Done,
      answer = "Risposta breve.",
    )
    var densityPx = 0f
    compose.setContent {
      val base = LocalDensity.current
      densityPx = base.density
      CompositionLocalProvider(
        LocalDensity provides Density(base.density, fontScale),
        LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
      ) {
        FluidTheme(EngineSettings(), systemBars = false) {
          val backdrop = rememberGlassBackdrop()
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().fluidAskAriaPage(ariaState))
            FluidAskAriaHome(ariaState, Modifier.align(Alignment.TopEnd).padding(16.dp), backdrop = backdrop)
            FluidAskAria(
              state = ariaState,
              turn = doneTurn,
              backdrop = backdrop,
              onSend = {},
              onCopy = {},
              onContinue = {},
            )
          }
        }
      }
    }
    fun advance(ms: Int = 300) {
      repeat((ms + 15) / 16) {
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeByFrame()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        compose.waitForIdle()
      }
    }
    advance(200)
    compose.onNodeWithTag(FluidAskAriaTags.Home).performClick()
    advance(900)

    val chipBounds = compose.onNodeWithTag(FluidAskAriaTags.Continue).fetchSemanticsNode().boundsInRoot
    val textNode = compose.onNodeWithText("PampAI", useUnmergedTree = true).fetchSemanticsNode()
    val layouts = mutableListOf<TextLayoutResult>()
    compose.onNodeWithText("PampAI", useUnmergedTree = true)
      .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    val layout = layouts.single()
    val textBounds = textNode.boundsInRoot
    val renderedHeight = layout.getLineBottom(layout.lineCount - 1) - layout.getLineTop(0)

    assertFalse("PampAI tagliato (didOverflowHeight) a fontScale=$fontScale", layout.didOverflowHeight)
    assertFalse("PampAI ellipsized a fontScale=$fontScale", (0 until layout.lineCount).any { layout.isLineEllipsized(it) })
    assertEquals("tutti i caratteri di PampAI impaginati", "PampAI".length, layout.getLineEnd(layout.lineCount - 1))
    assertTrue(
      "altezza testo PampAI (${textBounds.height}px) < altezza resa (${renderedHeight}px) a fontScale=$fontScale",
      textBounds.height + 0.5f >= renderedHeight,
    )
    assertTrue(
      "capsula PampAI (${chipBounds.height}px) deve contenere il testo ($renderedHeight px) a fontScale=$fontScale",
      chipBounds.height >= renderedHeight + 4f * densityPx,
    )
    assertTrue("testo PampAI dentro la capsula in alto", chipBounds.top <= textBounds.top + 0.5f)
    assertTrue("testo PampAI dentro la capsula in basso", chipBounds.bottom >= textBounds.bottom - 0.5f)
    if (expectExact32At100) {
      val expected32Px = 32f * densityPx
      assertTrue(
        "al 100% AskAriaPampaiChip resta alto 32 dp ($expected32Px px), trovati ${chipBounds.height} px",
        abs(chipBounds.height - expected32Px) <= 1f,
      )
    }
  }

  @Test fun `AskAriaPampaiChip al 100 per cento resta alto esattamente 32 dp`() {
    assertAskAriaPampaiChip(fontScale = 1.0f, expectExact32At100 = true)
  }

  @Test fun `AskAriaPampaiChip al 130 per cento non taglia PampAI`() {
    assertAskAriaPampaiChip(fontScale = 1.3f, expectExact32At100 = false)
  }

  @Test fun `AskAriaPampaiChip al 200 per cento non taglia PampAI`() {
    assertAskAriaPampaiChip(fontScale = 2.0f, expectExact32At100 = false)
  }
}

@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidContextLifts
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidGroupedItems
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import kotlin.math.roundToInt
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
 * F8.129 · M-126 e M-138 di Pampa Mail:
 * - **M-126** (Samsung S25, `B7-pressione.mp4`): a 120 Hz un gesto che parte gia' in movimento accendeva di grigio e
 *   gonfiava la riga di partenza (sia per `GlassTouchHighlight` di `contextMenuAnchor` che partiva a 0 ms e non si
 *   fermava su `cancel()`, sia per uno scorrimento lento sotto lo slop intero su `fluidRowPressable`).
 * - **M-138** (tablet scuro, `v-m103-cambio-zona-tablet-scuro.mp4` 13,44–13,79 s): su un tocco di una riga con
 *   `contextActions`, `contextMenuAnchor` gonfiava subito la riga di `1,02x` facendola uscire ~10 px dai bordi laterali
 *   della card con la macchia bianca radiale al centro.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h915dp-xhdpi")
class F8p129RowScrollFlashTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var host: FluidGlassModalHostState
  private lateinit var list: LazyListState
  private var clicks = 0

  private fun step(ms: Int, frameMs: Int = 8) {
    var left = ms
    while (left > 0) {
      val chunk = minOf(frameMs, left)
      compose.mainClock.advanceTimeBy(chunk.toLong())
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(chunk.toLong()))
      left -= chunk
    }
    compose.waitForIdle()
  }

  private fun show(withContextMenu: Boolean, themeMode: ThemeMode = ThemeMode.LIGHT) {
    clicks = 0
    compose.mainClock.autoAdvance = false
    compose.setContent {
      val modals = rememberFluidGlassModalHostState()
      host = modals
      FluidTheme(
        settings = remember { EngineSettings(themeMode = themeMode, dynamicColorEnabled = false) },
        systemBars = false,
      ) {
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
          val state = rememberLazyListState()
          list = state
          LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(24.dp)) {
            fluidGroupedItems(count = 40, key = { "mail-$it" }) { id ->
              FluidListRow(
                title = "Mail $id",
                subtitle = "Ciao",
                onClick = { clicks++ },
                contextActions = if (withContextMenu) ({ listOf(FluidContextAction("Archivia") {}) }) else null,
              )
            }
          }
        }
      }
    }
    step(240, frameMs = 16)
  }

  /** Riquadro vuoto della riga nella fascia destra (dove il testo non arriva, e dove cade anche la macchia). */
  private fun patch(rowTitle: String = "Mail 3"): Rect? {
    val node = compose.onNodeWithText(rowTitle).fetchSemanticsNode()
    val row = node.boundsInRoot
    val h = compose.activity.window.decorView.height.toFloat()
    val top = row.center.y - 4f
    val bottom = row.center.y + 4f
    if (top < 0f || bottom > h || row.height < 20f) return null
    return Rect(row.left + row.width * 0.55f, top, row.left + row.width * 0.75f, bottom)
  }

  /** Striscia subito FUORI dal bordo sinistro della card della lista (2..8 px a sinistra della riga). */
  private fun outsideLeft(rowTitle: String): Rect {
    val row = compose.onNodeWithText(rowTitle).fetchSemanticsNode().boundsInRoot
    return Rect((row.left - 8f).coerceAtLeast(0f), row.center.y - 4f, (row.left - 2f).coerceAtLeast(1f), row.center.y + 4f)
  }

  private fun mean(rect: Rect): FloatArray {
    val region = android.graphics.Rect(
      rect.left.roundToInt(), rect.top.roundToInt(), rect.right.roundToInt(), rect.bottom.roundToInt(),
    )
    val bitmap = Bitmap.createBitmap(region.width(), region.height(), Bitmap.Config.ARGB_8888)
    compose.runOnIdle {
      PixelCopy.request(
        compose.activity.window, region, bitmap, { assertEquals(PixelCopy.SUCCESS, it) },
        Handler(Looper.getMainLooper()),
      )
    }
    shadowOf(Looper.getMainLooper()).idle()
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    bitmap.recycle()
    return FloatArray(3) { c -> pixels.sumOf { it shr (16 - 8 * c) and 0xff }.toFloat() / pixels.size }
  }

  private fun tint(rest: FloatArray, rect: Rect): Float =
    mean(rect).let { now -> (0..2).sumOf { abs(now[it] - rest[it]).toDouble() }.toFloat() }

  private fun swell(): Float = compose.runOnIdle {
    host.entries.maxOfOrNull { FluidContextLifts.of(it)?.anchorScale?.invoke() ?: 1f } ?: 1f
  }

  private val lit = 15f
  private val dark = 4f

  @Test fun `M-126 un gesto a 120 Hz che parte gia' in movimento su una riga col menu non la accende ne' la gonfia`() {
    show(withContextMenu = true)
    val rest = mean(requireNotNull(patch("Mail 6")))
    val at = compose.onNodeWithText("Mail 6").fetchSemanticsNode().boundsInRoot.center
    compose.onRoot().performTouchInput { down(at) }
    var y = at.y
    val seenTint = ArrayList<Float>()
    val seenSwell = ArrayList<Float>()
    repeat(30) {
      step(8, frameMs = 8)
      y -= 10f
      compose.onRoot().performTouchInput { moveTo(Offset(at.x, y), delayMillis = 0) }
      patch("Mail 6")?.let { seenTint += tint(rest, it) }
      seenSwell += swell()
    }
    compose.onRoot().performTouchInput { up() }
    step(240, frameMs = 16)
    val maxTint = seenTint.maxOrNull() ?: 0f
    val maxSwell = seenSwell.maxOrNull() ?: 1f
    println("F8p129 scroll 120Hz con menu: maxTint=$maxTint maxSwell=$maxSwell tint=${seenTint.joinToString { "%.1f".format(it) }}")
    assertTrue("la lista deve avere scorso", list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0)
    assertEquals("scorrendo non si apre niente", 0, clicks)
    assertFalse("scorrendo non si apre il menu", compose.runOnIdle { host.entries.any { it.visible } })
    assertTrue("la riga si e' accesa di grigio durante lo scorrimento a 120 Hz (picco $maxTint): $seenTint", maxTint < dark)
    assertTrue("la riga si e' gonfiata durante lo scorrimento a 120 Hz (picco $maxSwell)", maxSwell <= 1.001f)
  }

  @Test fun `M-126 uno scorrimento lento a 120 Hz che parte subito non accende la riga`() {
    show(withContextMenu = false)
    val rest = mean(requireNotNull(patch("Mail 6")))
    val at = compose.onNodeWithText("Mail 6").fetchSemanticsNode().boundsInRoot.center
    compose.onRoot().performTouchInput { down(at) }
    var y = at.y
    val seenTint = ArrayList<Float>()
    repeat(20) {
      step(8, frameMs = 8)
      y -= 0.78f
      compose.onRoot().performTouchInput { moveTo(Offset(at.x, y), delayMillis = 0) }
      patch("Mail 6")?.let { seenTint += tint(rest, it) }
    }
    repeat(16) {
      step(8, frameMs = 8)
      y -= 8f
      compose.onRoot().performTouchInput { moveTo(Offset(at.x, y), delayMillis = 0) }
      patch("Mail 6")?.let { seenTint += tint(rest, it) }
    }
    compose.onRoot().performTouchInput { up() }
    step(240, frameMs = 16)
    val maxTint = seenTint.maxOrNull() ?: 0f
    println("F8p129 scroll lento 120Hz senza menu: maxTint=$maxTint tint=${seenTint.joinToString { "%.1f".format(it) }}")
    assertTrue("la lista deve avere scorso", list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0)
    assertEquals("scorrendo non si apre niente", 0, clicks)
    assertTrue(
      "un dito che parte gia' muovendosi a 120 Hz non deve accendere la riga (picco $maxTint): $seenTint",
      maxTint < dark,
    )
  }

  @Test
  @Config(sdk = [35], qualifiers = "it-w1205dp-h753dp-xhdpi")
  fun `M-138 sul tablet scuro un tocco sulla riga col menu non esce dai lati della card`() {
    show(withContextMenu = true, themeMode = ThemeMode.DARK)
    val inside = requireNotNull(patch("Mail 3"))
    val outside = outsideLeft("Mail 3")
    val restInside = mean(inside)
    val restOutside = mean(outside)
    val at = compose.onNodeWithText("Mail 3").fetchSemanticsNode().boundsInRoot.center
    compose.onRoot().performTouchInput { down(at) }
    step(48, frameMs = 8)
    compose.onRoot().performTouchInput { up() }
    val seenInside = ArrayList<Float>()
    val seenOutside = ArrayList<Float>()
    val seenSwell = ArrayList<Float>()
    repeat(16) {
      step(16, frameMs = 16)
      seenInside += tint(restInside, inside)
      seenOutside += tint(restOutside, outside)
      seenSwell += swell()
    }
    step(360, frameMs = 16)
    val maxOutside = seenOutside.maxOrNull() ?: 0f
    val maxSwell = seenSwell.maxOrNull() ?: 1f
    println("F8p129 M-138 tablet scuro: maxOutside=$maxOutside maxSwell=$maxSwell inside=${seenInside.take(6).joinToString { "%.1f".format(it) }}")
    assertEquals("il tocco apre la riga", 1, clicks)
    assertTrue("il tocco accende la tinta dentro la card: $seenInside", seenInside.any { it >= lit })
    assertTrue("la tinta della riga premuta esce fuori dai lati della card (picco fuori $maxOutside): $seenOutside", maxOutside < dark)
    assertTrue("al tocco la riga non deve gonfiarsi oltre la card (picco $maxSwell)", maxSwell <= 1.001f)
  }

  @Test fun `guardia un tocco breve su una riga col menu continua ad accenderla e ad aprirla`() {
    show(withContextMenu = true)
    val rect = requireNotNull(patch("Mail 3"))
    val rest = mean(rect)
    val at = compose.onNodeWithText("Mail 3").fetchSemanticsNode().boundsInRoot.center
    compose.onRoot().performTouchInput { down(at) }
    step(32, frameMs = 8)
    compose.onRoot().performTouchInput { up() }
    val seenTint = ArrayList<Float>()
    val seenSwell = ArrayList<Float>()
    repeat(6) {
      step(16, frameMs = 16)
      seenTint += tint(rest, rect)
      seenSwell += swell()
    }
    step(480, frameMs = 16)
    val end = tint(rest, rect)
    println("F8p129 tocco breve con menu: tint=${seenTint.joinToString { "%.1f".format(it) }} swell=${seenSwell.max()} end=$end")
    assertEquals("il tocco breve apre la riga", 1, clicks)
    assertTrue("il tocco breve accende comunque la riga: $seenTint", seenTint.any { it >= lit })
    assertTrue("dopo mezzo secondo la riga e' spenta ($end)", end < dark)
  }

  @Test fun `M-126 un dito fermo accende e gonfia la riga col menu, e se poi scorre si spegne subito`() {
    show(withContextMenu = true)
    val rect = requireNotNull(patch("Mail 6"))
    val rest = mean(rect)
    val at = compose.onNodeWithText("Mail 6").fetchSemanticsNode().boundsInRoot.center
    compose.onRoot().performTouchInput { down(at) }
    step(192, frameMs = 16)
    val heldTint = tint(rest, rect)
    val heldSwell = swell()
    assertTrue("dopo 192 ms col dito fermo la riga e' accesa ($heldTint)", heldTint >= lit)
    assertTrue("dopo 192 ms col dito fermo la riga si gonfia ($heldSwell)", heldSwell > 1.004f)
    var y = at.y
    val seenTint = ArrayList<Float>()
    val seenSwell = ArrayList<Float>()
    var started = -1
    repeat(24) { stepIdx ->
      y -= 10f
      compose.onRoot().performTouchInput { moveTo(Offset(at.x, y), delayMillis = 0) }
      step(8, frameMs = 8)
      if (started < 0 && (list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0)) started = stepIdx
      patch("Mail 6")?.let { seenTint += tint(rest, it) }
      seenSwell += swell()
    }
    compose.onRoot().performTouchInput { up() }
    step(240, frameMs = 16)
    println("F8p129 fermo poi scroll (lista parte a passo $started): tint=${seenTint.joinToString { "%.1f".format(it) }}")
    assertTrue("la lista deve avere preso il gesto", started >= 0)
    val afterTint = seenTint.drop(started + 2)
    val afterSwell = seenSwell.drop(started + 2)
    assertTrue(
      "dopo che la lista scorre la tinta deve spegnersi subito: $seenTint",
      afterTint.isNotEmpty() && afterTint.all { it < dark },
    )
    assertTrue(
      "dopo che la lista scorre il gonfiore deve tornare subito a riposo: $seenSwell",
      afterSwell.isNotEmpty() && afterSwell.all { it <= 1.001f },
    )
  }
}

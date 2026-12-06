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
import dev.antigravity.fluidengine.ui.fluid.fluidGroupedItems
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import kotlin.math.roundToInt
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
 * F8.109 · M-116 di Pampa Mail: la tinta grigia di una riga (`fluidRowPressable`, quella di `FluidListRow`) dentro una lista
 * che scorre. Prima la riga si accendeva appena la lista diceva «premuto» (100 ms dopo il tocco) e, se il dito poi
 * scorreva, si spegneva in 260 ms: all'inizio di uno scorrimento un lampo grigio. Come le celle di iOS ora:
 *
 * 1. **un dito che parte a scorrere** dopo 160 ms non lascia la riga accesa: al più un fotogramma, quello in cui l'attesa
 *    della tinta finisce insieme al primo movimento (160 ms è al confine dei circa 150 ms dell'attesa, come su iOS un
 *    dito fermo 150 ms accende la cella), e già il fotogramma dopo è spenta. Sulla base la riga resta visibile per tutto
 *    lo scorrimento: si accende quando la lista dice «premuto» e sfuma in 260 ms mentre la lista scorre;
 * 2. **un dito fermo** accende la riga (dopo 150 ms è accesa) e, se poi scorre, la riga si **spegne subito**: due
 *    fotogrammi dopo il primo movimento della lista è spenta (sulla base sfuma per 260 ms);
 * 3. **un tocco breve** (30 ms) accende comunque la riga al rilascio, che poi sfuma (sulla base, più corto dei 100 ms
 *    della lista, poteva non accendersi affatto);
 * 4. **un dito tenuto** e rilasciato: la riga accesa sfuma e dopo mezzo secondo è spenta.
 *
 * La tinta si misura sui pixel: la media di un riquadro vuoto della riga (a destra del testo), contro la stessa riga a
 * riposo. La tinta di serie è `onSurface` al 7%: accesa la media cambia di una quindicina di unità.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h915dp-mdpi")
class F8p109RowPressTintTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var list: LazyListState
  private var clicks = 0

  private fun step(ms: Int) {
    repeat(ms / 16) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun show() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(dynamicColorEnabled = false) }, systemBars = false) {
        val state = rememberLazyListState()
        list = state
        LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(16.dp)) {
          fluidGroupedItems(count = 40, key = { "mail-$it" }) { id ->
            FluidListRow(title = "Mail $id", subtitle = "Ciao", onClick = { clicks++ })
          }
        }
      }
    }
    step(320)
  }

  /** Il riquadro vuoto della riga «Mail 3»: fra il 55% e il 75% della larghezza, a metà altezza. */
  private fun patch(): Rect {
    val row = compose.onNodeWithText("Mail 3").fetchSemanticsNode().boundsInRoot
    return Rect(row.left + row.width * 0.55f, row.center.y - 4f, row.left + row.width * 0.75f, row.center.y + 4f)
  }

  private fun mean(rect: Rect): FloatArray {
    val region = android.graphics.Rect(rect.left.roundToInt(), rect.top.roundToInt(), rect.right.roundToInt(),
      rect.bottom.roundToInt())
    val bitmap = Bitmap.createBitmap(region.width(), region.height(), Bitmap.Config.ARGB_8888)
    compose.runOnIdle {
      PixelCopy.request(compose.activity.window, region, bitmap, { assertEquals(PixelCopy.SUCCESS, it) },
        Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    bitmap.recycle()
    return FloatArray(3) { c -> pixels.sumOf { it shr (16 - 8 * c) and 0xff }.toFloat() / pixels.size }
  }

  /** Quanto è accesa la riga: la distanza della media del riquadro da quella a riposo (somma dei tre canali). */
  private fun tint(rest: FloatArray, rect: Rect): Float = mean(rect).let { now -> (0..2).sumOf { abs(now[it] - rest[it]).toDouble() }.toFloat() }

  private val lit = 15f
  private val dark = 4f

  @Test fun `un dito che parte a scorrere non lascia la riga accesa`() {
    show()
    val rect = patch()
    val rest = mean(rect)
    val at = compose.onNodeWithText("Mail 3").fetchSemanticsNode().boundsInRoot.center
    compose.onRoot().performTouchInput { down(at) }
    val seen = ArrayList<Float>()
    repeat(10) { // 160 ms col dito fermo: la lista ha gia' detto «premuto», la tinta aspetta ancora
      step(16)
      seen += tint(rest, rect)
    }
    // Il dito sale piano: la lista prende il gesto e scorre. Il riquadro segue la riga che sale.
    var y = at.y
    repeat(12) {
      y -= 12f
      compose.onRoot().performTouchInput { moveTo(Offset(at.x, y), delayMillis = 0) }
      step(16)
      seen += tint(rest, patch())
    }
    compose.onRoot().performTouchInput { up() }
    step(320)
    println("F8p109RowPressTint scorrere: ${seen.joinToString { "%.1f".format(it) }}")
    assertTrue("la lista deve avere preso il gesto", list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0)
    assertTrue("la riga resta accesa all'inizio dello scorrimento: ${seen.joinToString { "%.1f".format(it) }}",
      seen.count { it >= dark } <= 1)
    assertEquals("scorrendo non si apre niente", 0, clicks)
  }

  @Test fun `un dito fermo accende la riga e se poi scorre si spegne subito`() {
    show()
    val rect = patch()
    val rest = mean(rect)
    val at = compose.onNodeWithText("Mail 3").fetchSemanticsNode().boundsInRoot.center
    compose.onRoot().performTouchInput { down(at) }
    step(192)
    val held = tint(rest, rect)
    assertTrue("dopo 190 ms col dito fermo la riga è accesa ($held)", held >= lit)
    var y = at.y
    val seen = ArrayList<Float>()
    var started = -1
    repeat(12) { frame ->
      y -= 12f
      compose.onRoot().performTouchInput { moveTo(Offset(at.x, y), delayMillis = 0) }
      step(16)
      if (started < 0 && (list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0)) started = frame
      seen += tint(rest, patch())
    }
    compose.onRoot().performTouchInput { up() }
    step(320)
    println("F8p109RowPressTint accesa e poi scorrere (la lista parte al fotogramma $started): ${seen.joinToString { "%.1f".format(it) }}")
    assertTrue("la lista deve avere preso il gesto", started >= 0)
    val after = seen.drop(started + 2)
    assertTrue("due fotogrammi dopo che la lista scorre la riga è ancora accesa: ${seen.joinToString { "%.1f".format(it) }}",
      after.isNotEmpty() && after.all { it < dark })
  }

  @Test fun `un tocco breve accende comunque la riga`() {
    show()
    val rect = patch()
    val rest = mean(rect)
    val at = compose.onNodeWithText("Mail 3").fetchSemanticsNode().boundsInRoot.center
    compose.onRoot().performTouchInput { down(at) }
    step(32)
    compose.onRoot().performTouchInput { up() }
    val seen = ArrayList<Float>()
    repeat(4) {
      step(16)
      seen += tint(rest, rect)
    }
    step(480)
    val end = tint(rest, rect)
    println("F8p109RowPressTint tocco breve: ${seen.joinToString { "%.1f".format(it) }}, poi $end")
    assertEquals("il tocco apre la riga", 1, clicks)
    assertTrue("un tocco breve non accende la riga: ${seen.joinToString { "%.1f".format(it) }}", seen.any { it >= lit })
    assertTrue("dopo mezzo secondo la riga è spenta ($end)", end < dark)
  }

  @Test fun `un dito tenuto e rilasciato accende la riga che poi sfuma`() {
    show()
    val rect = patch()
    val rest = mean(rect)
    val at = compose.onNodeWithText("Mail 3").fetchSemanticsNode().boundsInRoot.center
    compose.onRoot().performTouchInput { down(at) }
    step(304)
    val held = tint(rest, rect)
    compose.onRoot().performTouchInput { up() }
    step(48)
    val fading = tint(rest, rect)
    step(480)
    val end = tint(rest, rect)
    println("F8p109RowPressTint dito tenuto: $held, in sfumatura $fading, alla fine $end")
    assertTrue("col dito tenuto la riga è accesa ($held)", held >= lit)
    assertTrue("appena rilasciata la riga sfuma, non si spegne di colpo ($fading)", fading >= dark)
    assertTrue("dopo mezzo secondo la riga è spenta ($end)", end < dark)
  }
}

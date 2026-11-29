package dev.antigravity.fluidengine.scan

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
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
 * R5 C9 (trovato da C3, `ScanReviewScreen.kt:223`) · La fila dei filtri non tiene le anteprime della pagina di prima.
 *
 * Le anteprime stavano in un `produceState` legato alla pagina, il cui contenitore non si azzera quando la pagina cambia:
 * se la foto ridotta della pagina nuova non c'e' (non si legge, o e' sparita dal disco) il lavoro usciva senza scrivere, e
 * sotto la pagina nuova restavano le anteprime di quella di prima, toccabili come se fossero sue.
 *
 * Due pagine di colori diversi (la prima rossa, la seconda blu); la foto della seconda si toglie dal disco. Si apre la fila
 * dei filtri sulla prima, poi si passa alla seconda: le caselle restano bianche (nessuna anteprima), non rosse.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScanFilterStripC9Test {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var state: FluidScanState
  private lateinit var scope: CoroutineScope

  private fun pump(ms: Long = 66) {
    androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeBy(ms)
    Thread.sleep(4)
    shadowOf(Looper.getMainLooper()).idle()
    compose.waitForIdle()
  }

  private fun pumpUntil(what: String, limit: Int = 400, condition: () -> Boolean) {
    repeat(limit) {
      if (runCatching(condition).getOrDefault(false)) return
      pump()
    }
    throw AssertionError("Non è successo: $what")
  }

  private fun sheet(argb: Int): Bitmap =
    Bitmap.createBitmap(420, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(argb) }

  /** La parte della casella «Foto» (il filtro senza ritocchi) che mostra l'anteprima: quanto e' rossa e quanto bianca. */
  private data class Tile(val red: Float, val white: Float)

  /** La finestra intera con PixelCopy (`captureToImage` non gira sotto Robolectric). */
  private fun window(): Bitmap {
    val window = compose.activity.window
    val full = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    compose.runOnUiThread { PixelCopy.request(window, full, { }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    return full
  }

  private fun photoTile(): Tile {
    val box = compose.onNodeWithTag(FluidScanTags.filter(FluidScanFilter.Photo)).fetchSemanticsNode().boundsInWindow
    val image = window()
    // La casella e' larga quanto la colonna; la scritta sta sotto (la casella e' un A4 in piedi).
    val w = box.width
    val h = minOf(w / ReviewDefaults.ThumbAspect, box.height)
    var red = 0
    var white = 0
    var all = 0
    for (y in (box.top + h * 0.2f).toInt() until (box.top + h * 0.8f).toInt()) {
      for (x in (box.left + w * 0.2f).toInt() until (box.left + w * 0.8f).toInt()) {
        if (x !in 0 until image.width || y !in 0 until image.height) continue
        val p = image.getPixel(x, y)
        val r = android.graphics.Color.red(p) / 255f
        val g = android.graphics.Color.green(p) / 255f
        val b = android.graphics.Color.blue(p) / 255f
        if (r > 0.7f && g < 0.3f && b < 0.3f) red++
        if (r > 0.95f && g > 0.95f && b > 0.95f) white++
        all++
      }
    }
    return Tile(red / all.coerceAtLeast(1).toFloat(), white / all.coerceAtLeast(1).toFloat())
  }

  @Test
  fun `passando a una pagina senza foto la fila dei filtri non tiene le anteprime di quella di prima`() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(EngineSettings()) {
        androidx.compose.runtime.CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          state = rememberFluidScanState(FluidScanOptions(autoCapture = false))
          scope = rememberCoroutineScope()
          if (state.pages.isNotEmpty()) {
            ScanReviewScreen(
              state = state, initial = 0, backdrop = rememberGlassBackdrop(), strings = FluidScanStrings(), saving = false,
              onBack = {}, onSave = {}, onCrop = { _, _ -> }, onRetake = { _, _ -> }, onEmpty = {}, onPageChange = {},
            )
          }
        }
      }
    }
    pump()
    compose.runOnIdle {
      scope.launch {
        state.add(sheet(0xFFD8261C.toInt()), FluidScanQuad.Full)
        state.add(sheet(0xFF1C3FD8.toInt()), FluidScanQuad.Full)
      }
    }
    pumpUntil("due pagine pulite") { state.pages.size == 2 && state.pages.all { state.thumbnail(it.id) != null } }
    // La foto della seconda pagina non c'e' piu' (il disco pieno, la cache pulita dal sistema): `photo` da' null.
    val second = state.pages[1]
    assertTrue("la foto della seconda pagina si toglie", second.photo.delete())

    compose.onNodeWithTag(FluidScanTags.Filter).performClick()
    var first = Tile(0f, 0f)
    for (i in 0 until 400) {
      first = runCatching { photoTile() }.getOrDefault(first)
      if (first.red > 0.9f) break
      pump()
    }
    assertTrue("le anteprime della prima pagina, rosse: $first", first.red > 0.9f)

    compose.onNodeWithTag(FluidScanTags.stripPage(1)).performClick()
    pump(800)
    pumpUntil("la seconda pagina e' quella guardata") { compose.onNodeWithTag(FluidScanTags.Review).fetchSemanticsNode() != null && pagerOnSecond() }
    pump(600)
    val tile = photoTile()
    assertEquals("sotto la seconda pagina nessuna anteprima della prima (rossa)", 0f, tile.red, 0.02f)
    assertTrue("la casella resta vuota, bianca: ${tile.white}", tile.white > 0.95f)
  }

  /** La capsula in alto dice «2 di 2» quando la pagina guardata e' la seconda. */
  private fun pagerOnSecond(): Boolean =
    compose.onNodeWithTag(FluidScanTags.stripPage(1)).fetchSemanticsNode().config
      .getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Selected) { null } == true
}
